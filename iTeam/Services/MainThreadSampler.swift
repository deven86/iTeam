import Foundation
import Darwin
import MachO

/// Reads where the screen (main) thread is while it is frozen, from the watchdog thread.
///
/// No signal is sent (interrupting SwiftUI mid-draw with a signal crashed the app in build 120). Instead the
/// main thread is paused for a fraction of a millisecond, its registers and frame chain are copied, and it is
/// resumed. Between pause and resume nothing here allocates memory or takes a lock, so it cannot deadlock
/// with whatever the main thread was doing.
enum MainThreadSampler {
    private static let maxFrames = 80
    /// Allocated once, long before any pause.
    nonisolated(unsafe) private static let buf = UnsafeMutablePointer<UInt>.allocate(capacity: 80)
    nonisolated(unsafe) private static var images: [(start: UInt, end: UInt, name: String)] = []
    nonisolated(unsafe) private static var ready = false

    static var isOn: Bool { !UserDefaults.standard.bool(forKey: "crash.sampler.off") }

    /// Notes where every loaded library sits, so addresses can be written as "name+offset" (decoded later with the build's symbols).
    static func prepare() {
        guard !ready else { return }
        var list: [(start: UInt, end: UInt, name: String)] = []
        for i in 0..<_dyld_image_count() {
            guard let h = _dyld_get_image_header(i), let n = _dyld_get_image_name(i) else { continue }
            let name = (String(cString: n) as NSString).lastPathComponent
            let start = UInt(bitPattern: h)
            var size: UInt = 0
            var p = UnsafeRawPointer(h).advanced(by: MemoryLayout<mach_header_64>.size)
            for _ in 0..<h.pointee.ncmds {
                let lc = p.assumingMemoryBound(to: load_command.self).pointee
                if lc.cmd == UInt32(LC_SEGMENT_64) {
                    let seg = p.assumingMemoryBound(to: segment_command_64.self).pointee
                    if seg.segname.0 == 0x5F, seg.segname.1 == 0x5F, seg.segname.2 == 0x54, seg.segname.3 == 0x45, seg.segname.4 == 0x58, seg.segname.5 == 0x54 {   // "__TEXT"
                        size = UInt(seg.vmsize)
                        break
                    }
                }
                if lc.cmdsize == 0 { break }
                p = p.advanced(by: Int(lc.cmdsize))
            }
            if size > 0 { list.append((start, start + size, name)) }
        }
        images = list.sorted { $0.start < $1.start }
        ready = true
    }

    /// Copies the main thread's return addresses into `buf` (leaf first). Returns how many.
    @inline(never) private static func capture(_ thread: thread_t) -> Int {
        var n = 0
        #if arch(arm64)
        guard thread_suspend(thread) == KERN_SUCCESS else { return 0 }
        var state = arm_thread_state64_t()
        var count = mach_msg_type_number_t(MemoryLayout<arm_thread_state64_t>.size / MemoryLayout<natural_t>.size)
        let kr = withUnsafeMutablePointer(to: &state) { sp in
            sp.withMemoryRebound(to: natural_t.self, capacity: Int(count)) { thread_get_state(thread, ARM_THREAD_STATE64, $0, &count) }
        }
        if kr == KERN_SUCCESS {
            let mask: UInt = 0x0000_000F_FFFF_FFFF      // drops pointer-signing bits from return addresses
            buf[0] = UInt(state.__pc) & mask
            buf[1] = UInt(state.__lr) & mask
            n = 2
            var fp = UInt(state.__fp)
            var frame: (UInt, UInt) = (0, 0)
            while n < maxFrames && fp != 0 && fp & 7 == 0 {
                var got: vm_size_t = 0
                let ok = withUnsafeMutablePointer(to: &frame) { fpPtr in
                    vm_read_overwrite(mach_task_self_, vm_address_t(fp), 16, vm_address_t(UInt(bitPattern: fpPtr)), &got)
                }
                if ok != KERN_SUCCESS || got != 16 { break }
                let ret = frame.1 & mask
                if ret == 0 { break }
                buf[n] = ret
                n += 1
                if frame.0 <= fp { break }              // the caller's frame is always higher up the stack
                fp = frame.0
            }
        }
        thread_resume(thread)
        #endif
        return n
    }

    /// One line: "SwiftUICore+192608 < AttributeGraph+65352 < iTeam+2188980 < …" (leaf first), or nil.
    static func sample() -> String? {
        guard isOn, ready, let main = CrashReporter.mainThread else { return nil }
        let n = capture(pthread_mach_thread_np(main))
        guard n > 0 else { return nil }
        var parts: [String] = []
        var last = ""
        var run = 0
        for i in 0..<n {
            let a = buf[i]
            var text = "?"
            // Images are sorted by start: the last one starting at or before the address.
            var lo = 0, hi = images.count - 1, hit = -1
            while lo <= hi {
                let mid = (lo + hi) / 2
                if images[mid].start <= a { hit = mid; lo = mid + 1 } else { hi = mid - 1 }
            }
            if hit >= 0, a < images[hit].end {
                let im = images[hit]
                // Frames inside iTeam keep their exact offset; system frames keep only the library name.
                text = im.name == "iTeam" ? "iTeam+\(a - im.start)" : im.name
            }
            if text == last { run += 1; continue }
            if run > 0, let l = parts.popLast() { parts.append(l + "×\(run + 1)") }
            parts.append(text); last = text; run = 0
        }
        if run > 0, let l = parts.popLast() { parts.append(l + "×\(run + 1)") }
        return parts.prefix(48).joined(separator: " < ")
    }
}
