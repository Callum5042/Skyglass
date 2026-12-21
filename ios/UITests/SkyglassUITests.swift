import XCTest

final class SkyglassUITests: XCTestCase {
    private var app: XCUIApplication!
    override func setUpWithError() throws {
        continueAfterFailure = false
        app = XCUIApplication()
        app.launchArguments = ["-skyglass-demo"]
        app.launch()
        // A bare accessibility web view exists before the offline catalogue and scripts finish loading.
        XCTAssertTrue(button("Search").waitForExistence(timeout: 25))
    }
    private func button(_ prefix: String) -> XCUIElement {
        app.webViews.buttons.matching(NSPredicate(format: "label BEGINSWITH[c] %@", prefix)).firstMatch
    }
    private func tap(_ prefix: String, file: StaticString = #filePath, line: UInt = #line) {
        let e = button(prefix)
        if !e.waitForExistence(timeout: 4) || !e.isHittable {
            // WebKit need not expose off-screen nodes until their scroll region comes into view.
            for _ in 0..<6 {
                if e.exists && e.isHittable { break }
                app.webViews.firstMatch.swipeUp()
            }
        }
        XCTAssertTrue(e.exists && e.isHittable, "Missing or unreachable button: " + prefix, file: file, line: line)
        e.tap()
    }
    private func capture(_ title: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = title; a.lifetime = .keepAlways; add(a)
    }
    func testSearchFindAndTonight() {
        XCTAssertTrue(button("Search").waitForExistence(timeout:15))
        capture("Sky chart")
        tap("Search")
        // WKWebView exposes HTML search inputs as either a search field or a text field depending on iOS.
        let web = app.webViews.firstMatch
        let field = web.searchFields.firstMatch.exists ? web.searchFields.firstMatch : web.textFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout:8)); field.tap(); field.typeText("M31")
        tap("Andromeda Galaxy")
        XCTAssertTrue(button("Find in sky").exists); capture("Andromeda detail")
        tap("Find in sky")
        XCTAssertTrue(button("Clear find target").waitForExistence(timeout:8))
        tap("Tonight")
        XCTAssertTrue(app.webViews.descendants(matching: .any).matching(NSPredicate(format:"label CONTAINS[c] %@", "astronomical dusk")).firstMatch.waitForExistence(timeout:8))
        capture("Tonight")
    }
    func testDisplayAndManualObserverWithoutPermissions() {
        tap("Display"); tap("Apply coordinates"); tap("Close")
        XCTAssertTrue(app.webViews.descendants(matching: .any).matching(NSPredicate(format:"label CONTAINS[c] %@", "Manual location")).firstMatch.waitForExistence(timeout:8))
        tap("Display"); tap("Use rear camera")
        XCTAssertTrue(app.webViews.descendants(matching: .any).matching(NSPredicate(format:"label CONTAINS[c] %@", "unavailable in preview")).firstMatch.waitForExistence(timeout:8))
    }
}
