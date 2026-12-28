import XCTest

final class ScrollGestureTests: XCTestCase {
    private enum Direction { case left, right }

    @MainActor
    private func launch(calendar: Bool = false, english: Bool = false) -> XCUIApplication {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-AppleLanguages", english ? "(en)" : "(he)",
            "-AppleLocale", english ? "en_US" : "he_IL"
        ]
        if english { app.launchArguments.append("--english") }
        if calendar { app.launchArguments.append("--calendar") }
        app.launch()
        XCTAssertTrue(app.staticTexts["position"].waitForExistence(timeout: 20))
        return app
    }

    @MainActor
    private func reader(in app: XCUIApplication) -> XCUIElement {
        let reader = app.descendants(matching: .any).matching(identifier: "reader").firstMatch
        XCTAssertTrue(reader.waitForExistence(timeout: 5))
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
        let result = XCTWaiter.wait(for: [change], timeout: 5)
        XCTAssertEqual(result, .completed, "Expected \(expected), saw \(position.label)", line: line)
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
