import XCTest

final class ScrollGestureTests: XCTestCase {
    private enum Direction { case left, right }

    // A cold simulator can take several seconds to fetch a single accessibility snapshot.
    private let snapshotTimeout: TimeInterval = 30

    @MainActor
    private func launch(calendar: Bool = false, english: Bool = false, curl: Bool = false) -> XCUIApplication {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-AppleLanguages", english ? "(en)" : "(he)",
            "-AppleLocale", english ? "en_US" : "he_IL"
        ]
        if english { app.launchArguments.append("--english") }
        if calendar { app.launchArguments.append("--calendar") }
        if curl { app.launchArguments.append("--curl") }
        if curl && calendar { app.launchArguments.append("--vertical") }
        app.launch()
        XCTAssertTrue(app.staticTexts["position"].waitForExistence(timeout: snapshotTimeout))
        return app
    }

    @MainActor
    private func reader(in app: XCUIApplication) -> XCUIElement {
        let reader = app.descendants(matching: .any).matching(identifier: "reader").firstMatch
        XCTAssertTrue(reader.waitForExistence(timeout: snapshotTimeout))
        return reader
    }

    @MainActor
    private func drag(_ direction: Direction, on book: XCUIElement) {
        // Cross half the physical width on either device and release at rest.
        let left = book.coordinate(withNormalizedOffset: CGVector(dx: 0.12, dy: 0.44))
        let right = book.coordinate(withNormalizedOffset: CGVector(dx: 0.88, dy: 0.44))
        let start = direction == .right ? left : right
        let end = direction == .right ? right : left
        start.press(forDuration: 0.08, thenDragTo: end, withVelocity: .fast, thenHoldForDuration: 0.15)
    }

    @MainActor
    private func assertPage(_ page: Int, turns: Int, in app: XCUIApplication, line: UInt = #line) {
        let position = app.staticTexts["position"]
        let expected = "Selection \(page), turns \(turns)"
        let predicate = NSPredicate(format: "label == %@", expected)
        let change = XCTNSPredicateExpectation(predicate: predicate, object: position)
        let result = XCTWaiter.wait(for: [change], timeout: snapshotTimeout)
        XCTAssertEqual(result, .completed, "Expected \(expected), saw \(position.label)", line: line)
    }

    @MainActor
    func testHebrewCurlLeavesEdgeTapsToPageContent() {
        let app = launch(curl: true)
        let book = reader(in: app)
        let left = book.coordinate(withNormalizedOffset: CGVector(dx: 0.03, dy: 0.55))
        let right = book.coordinate(withNormalizedOffset: CGVector(dx: 0.97, dy: 0.55))
        left.tap()
        XCTAssertEqual(app.staticTexts["taps"].label, "Taps 1")
        assertPage(0, turns: 0, in: app)
        left.press(forDuration: 0.08, thenDragTo: right, withVelocity: .fast, thenHoldForDuration: 0.15)
        assertPage(1, turns: 1, in: app)
        right.press(forDuration: 0.08, thenDragTo: left, withVelocity: .fast, thenHoldForDuration: 0.15)
        assertPage(0, turns: 2, in: app)
        XCTAssertEqual(app.staticTexts["taps"].label, "Taps 1")
    }

    @MainActor
    func testHebrewCalendarCurlsUpAndReturnsDown() {
        let app = launch(calendar: true, curl: true)
        let book = reader(in: app)
        let bottom = book.coordinate(withNormalizedOffset: CGVector(dx: 0.45, dy: 0.97))
        let top = book.coordinate(withNormalizedOffset: CGVector(dx: 0.45, dy: 0.03))
        bottom.tap()
        XCTAssertEqual(app.staticTexts["taps"].label, "Taps 1")
        assertPage(5, turns: 0, in: app)
        bottom.press(forDuration: 0.08, thenDragTo: top, withVelocity: .fast, thenHoldForDuration: 0.15)
        assertPage(6, turns: 1, in: app)
        top.press(forDuration: 0.08, thenDragTo: bottom, withVelocity: .fast, thenHoldForDuration: 0.15)
        assertPage(5, turns: 2, in: app)
        XCTAssertEqual(app.staticTexts["taps"].label, "Taps 1")
    }

    @MainActor
    func testHebrewFirstPageAndRoundTrip() {
        let app = launch()
        let book = reader(in: app)
        assertPage(0, turns: 0, in: app)
        drag(.left, on: book)
        assertPage(0, turns: 0, in: app)
        drag(.right, on: book)
        assertPage(1, turns: 1, in: app)
        drag(.left, on: book)
        assertPage(0, turns: 2, in: app)
    }

    @MainActor
    func testHebrewCalendarCancelsShortDragAndAdvancesRight() {
        let app = launch(calendar: true)
        let book = reader(in: app)
        assertPage(5, turns: 0, in: app)
        // A tenth of the page width with no fling should settle back on the same page.
        let start = book.coordinate(withNormalizedOffset: CGVector(dx: 0.4, dy: 0.5))
        let end = book.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        start.press(forDuration: 0.05, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.4)
        assertPage(5, turns: 0, in: app)
        drag(.right, on: book)
        assertPage(6, turns: 1, in: app)
    }

    @MainActor
    func testEnglishAdvancesLeft() {
        let app = launch(english: true)
        let book = reader(in: app)
        assertPage(0, turns: 0, in: app)
        drag(.left, on: book)
        assertPage(1, turns: 1, in: app)
        drag(.right, on: book)
        assertPage(0, turns: 2, in: app)
    }
}
