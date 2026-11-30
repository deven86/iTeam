import Foundation
import os

/// Counts how often key screens redraw. A screen redrawing dozens of times a second is a redraw loop,
/// which freezes the app until iOS kills it; the crash report then names the screen.
enum RenderCount {
    private static let lock = OSAllocatedUnfairLock(initialState: [String: Int]())
    /// Call at the top of a view's body: `let _ = RenderCount.tick("ChatList")`.
    @discardableResult
    static func tick(_ name: String) -> Bool {
        lock.withLock { $0[name, default: 0] += 1 }
        return true
    }
    /// Counts since the last call (and resets them). Used once a second by the freeze detector.
    static func drain() -> [String: Int] {
        lock.withLock { s in let out = s; s = [:]; return out }
    }
}
