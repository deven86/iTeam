import XCTest

/// A check run on the simulator with sample data (never real data): opens the screens people reported as
/// freezing or closing by themselves, and takes pictures of the main screens on iPhone and iPad.
/// Run by .github/workflows/ui-probe.yml; it is not part of the app that ships.
final class ProbeTests: XCTestCase {
    private var app: XCUIApplication!
    private var isPad: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    override func setUp() {
        continueAfterFailure = true
        app = XCUIApplication()
    }

    private func launch(_ screen: String) {
        app.terminate()
        app.launchArguments = ["-uiScreenshots", "-probe", "-screen", screen]
        app.launch()
        sleep(isPad ? 9 : 8)
    }

    private func note(_ s: String) { print("PROBE: " + s) }

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
        note("shot " + name)
    }

    private func dump(_ name: String) {
        let a = XCTAttachment(string: app.debugDescription)
        a.name = name + "_tree"
        a.lifetime = .keepAlways
        add(a)
    }

    private func find(_ label: String, contains: Bool = false, timeout: TimeInterval = 6) -> XCUIElement? {
        let p = contains ? NSPredicate(format: "label CONTAINS[c] %@", label) : NSPredicate(format: "label == %@", label)
        let b = app.buttons.matching(p).firstMatch
        if b.waitForExistence(timeout: timeout) { return b }
        let t = app.staticTexts.matching(p).firstMatch
        if t.exists { return t }
        let c = app.cells.matching(p).firstMatch
        if c.exists { return c }
        return nil
    }

    /// Taps the first element with this label, scrolling down a few times if it is off screen.
    @discardableResult private func tap(_ label: String, contains: Bool = false, scrolls: Int = 7, timeout: TimeInterval = 6) -> Bool {
        var tries = 0
        while tries <= scrolls {
            if let e = find(label, contains: contains, timeout: tries == 0 ? timeout : 1.5), e.isHittable {
                e.tap()
                note("tapped " + label)
                return true
            }
            if scrolls == 0 { break }
            app.swipeUp()
            tries += 1
        }
        note("MISSING " + label)
        return false
    }

    private func has(_ label: String, contains: Bool = false) -> Bool {
        let p = contains ? NSPredicate(format: "label CONTAINS[c] %@", label) : NSPredicate(format: "label == %@", label)
        return app.descendants(matching: .any).matching(p).firstMatch.exists
    }

    private func goSettings() {
        if app.tabBars.buttons["Settings"].exists { app.tabBars.buttons["Settings"].tap() } else { _ = tap("Settings", scrolls: 0) }
        sleep(2)
    }

    /// After a second sheet opens on top of a module, does the module stay?
    private func watch(_ name: String, sheetTitle: String, under: String) {
        for (i, wait) in [1, 2, 3, 4].enumerated() {
            sleep(UInt32(wait))
            shot("\(name)_\(i)")
            note("\(name) t\(i): sheet '\(sheetTitle)' \(has(sheetTitle) ? "OPEN" : "gone") · module '\(under)' \(has(under) ? "there" : "not found")")
        }
    }

    // MARK: iPhone — the reported problems

    func test1_NestedSheets() throws {
        try XCTSkipIf(isPad)
        launch("settings")
        shot("N00_settings")
        // Roster opened from the Modules tiles, then "Add work" (a second sheet).
        if tap("Roster") {
            sleep(3); shot("N10_roster"); dump("N10_roster")
            if tap("Add work", scrolls: 0) { watch("N11_roster_add", sheetTitle: "Add work", under: "Roster") }
            dump("N12_after")
        }
        // Builder → project → Trail → Connect (the screen recording).
        launch("settings")
        if tap("Builder & Infra") {
            sleep(3); shot("N20_builder"); dump("N20_builder")
            if tap("Project details & documents", scrolls: 2) {
                sleep(2); shot("N21_project")
                if tap("Connect to a meeting, task, record…", scrolls: 6) || tap("Connect to", contains: true, scrolls: 2) {
                    watch("N22_connect", sheetTitle: "Connect to…", under: "Project")
                }
                dump("N23_after")
            }
        }
        // HR → a person → Issue (a second sheet).
        launch("settings")
        if tap("HR") {
            sleep(3); shot("N30_hr")
            if tap("Asha Patil", scrolls: 2) {
                sleep(3); shot("N31_person")
                if tap("Issue a warning", contains: false, scrolls: 3) || tap("warning", contains: true, scrolls: 1) { watch("N32_issue", sheetTitle: "Warning", under: "Asha Patil") }
            }
        }
    }

    func test2_Portfolio() throws {
        try XCTSkipIf(isPad)
        launch("settings")
        if tap("My portfolio", scrolls: 5) {
            sleep(4); shot("P10_portfolio"); dump("P10_portfolio")
            note("portfolio: title \(app.navigationBars["My portfolio"].exists) · company card \(has("Sunrise Traders"))")
            if tap("My file", scrolls: 1) { sleep(4); shot("P11_myfile"); note("my file: opened, warning row \(has("Late three days this month", contains: true))") }
        }
        launch("settings")
        if tap("Companies, roles & kiosk", scrolls: 5) || tap("Companies", contains: true, scrolls: 2) { sleep(3); shot("P20_companies") }
        if tap("How to use iTeam", scrolls: 4) { sleep(4); shot("P30_guide") }
    }

    // MARK: Pictures of the main screens (iPhone and iPad)

    func test3_Screens() {
        let prefix = isPad ? "pad" : "phone"
        for s in ["chats", "chat", "tasks", "attendance", "finance", "legal", "roster", "hr", "build", "settings"] {
            launch(s)
            if isPad { XCUIDevice.shared.orientation = .landscapeLeft; sleep(2) }
            shot("\(prefix)_\(s)")
            if s == "settings" { app.swipeUp(); sleep(1); shot("\(prefix)_settings_2"); app.swipeUp(); sleep(1); shot("\(prefix)_settings_3") }
            if s == "roster" {
                for mode in ["Week", "Month", "Year"] { if tap(mode, scrolls: 0, timeout: 2) { sleep(1); shot("\(prefix)_roster_\(mode.lowercased())") } }
            }
        }
        if isPad {
            XCUIDevice.shared.orientation = .portrait
            launch("chats"); shot("pad_chats_portrait")
            launch("roster"); shot("pad_roster_portrait")
        }
    }
}
