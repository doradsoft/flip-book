#if canImport(UIKit)
import SwiftUI
import UIKit
import XCTest

@testable import FlipBook

private final class FlipBookRenderRecorder {
    private(set) var entries: [String] = []

    func text(version: Int, pageID: Int, pane: FlipBookPane) -> Text {
        entries.append("\(version)-\(pageID)-\(pane.rawValue)")
        return Text("render \(version)")
    }

    func removeAll() {
        entries.removeAll()
    }
}

final class FlipBookReaderTests: XCTestCase {
    @MainActor
    func testVisibleSpreadPositionUsesPrimaryLeaf() {
        let companion = FlipBookHostingController(
            pageID: AnyHashable(2),
            pane: .companion,
            rootView: AnyView(EmptyView())
        )
        let primary = FlipBookHostingController(
            pageID: AnyHashable(3),
            pane: .primary,
            rootView: AnyView(EmptyView())
        )

        XCTAssertEqual(
            FlipBookVisiblePosition.logicalIndex(
                in: [companion, primary],
                usesSpreadLeaves: true,
                indexByID: [AnyHashable(2): 1, AnyHashable(3): 2]
            ),
            2
        )
        XCTAssertEqual(
            FlipBookVisiblePosition.logicalIndex(
                in: [companion],
                usesSpreadLeaves: false,
                indexByID: [AnyHashable(2): 1, AnyHashable(3): 2]
            ),
            1
        )
        XCTAssertNil(
            FlipBookVisiblePosition.logicalIndex(
                in: [companion], usesSpreadLeaves: true, indexByID: [AnyHashable(2): 1]
            )
        )
    }

    @MainActor
    func testHebrewCurlDataSourcePairsLeavesAndStopsAtBothEnds() throws {
        let coordinator = FlipBookReaderCoordinator<Int, Text>()
        let container = FlipBookContainerViewController()
        let reader = FlipBookReader(
            pages: [10, 30].map { FlipBookPageDescriptor(id: $0) },
            selection: .constant(10),
            configuration: .hebrew(usesSpread: true)
        ) { id, pane in Text("\(id) \(pane.rawValue)") }
        coordinator.configure(container: container, parent: reader)

        let controller = try XCTUnwrap(container.children.first as? UIPageViewController)
        XCTAssertEqual(controller.view.semanticContentAttribute, .forceRightToLeft)
        let visible = try XCTUnwrap(controller.viewControllers?.first as? FlipBookHostingController)
        let first = try XCTUnwrap(
            visible.pane == .companion
                ? visible
                : coordinator.pageViewController(controller, viewControllerBefore: visible)
                    as? FlipBookHostingController
        )
        XCTAssertEqual(first.pane, .companion)
        XCTAssertEqual(first.pageID, AnyHashable(10))
        XCTAssertNil(coordinator.pageViewController(controller, viewControllerBefore: first))

        var leaf = first
        for (id, pane) in [(10, FlipBookPane.primary), (30, .companion), (30, .primary)] {
            let next = try XCTUnwrap(
                coordinator.pageViewController(controller, viewControllerAfter: leaf) as? FlipBookHostingController
            )
            XCTAssertEqual(next.pageID, AnyHashable(id))
            XCTAssertEqual(next.pane, pane)
            let previous = try XCTUnwrap(
                coordinator.pageViewController(controller, viewControllerBefore: next) as? FlipBookHostingController
            )
            XCTAssertEqual(previous.pageID, leaf.pageID)
            XCTAssertEqual(previous.pane, leaf.pane)
            leaf = next
        }
        XCTAssertNil(coordinator.pageViewController(controller, viewControllerAfter: leaf))
    }

    @MainActor
    func testDataUpdateRefreshesBothRealizedSpreadPanes() {
        let recorder = FlipBookRenderRecorder()
        let selection = Binding.constant(1)
        let pages = [FlipBookPageDescriptor(id: 1)]
        let configuration = FlipBookConfiguration.hebrew(usesSpread: true)
        let makeReader = { (version: Int) -> FlipBookReader<Int, Text> in
            FlipBookReader(
                pages: pages,
                selection: selection,
                configuration: configuration,
                content: { pageID, pane in
                    recorder.text(version: version, pageID: pageID, pane: pane)
                }
            )
        }
        let coordinator = FlipBookReaderCoordinator<Int, Text>()
        let container = FlipBookContainerViewController()

        coordinator.configure(container: container, parent: makeReader(0))
        recorder.removeAll()
        coordinator.configure(container: container, parent: makeReader(1))

        XCTAssertTrue(recorder.entries.contains("1-1-companion"))
        XCTAssertTrue(recorder.entries.contains("1-1-primary"))
    }

    @MainActor
    func testVerticalHebrewReaderTurnsUpWithAndWithoutMotion() throws {
        let coordinator = FlipBookReaderCoordinator<Int, Text>()
        let container = FlipBookContainerViewController()
        for reduced in [false, true] {
            let reader = FlipBookReader(
                pages: [10, 20].map { FlipBookPageDescriptor(id: $0, hasCompanion: false) },
                selection: .constant(10),
                configuration: FlipBookConfiguration(reduceMotion: reduced, allowsTapToTurn: false, axis: .vertical),
                content: { id, _ in Text(String(id)) }
            )
            coordinator.configure(container: container, parent: reader)
            let controller = try XCTUnwrap(container.children.first as? UIPageViewController)
            XCTAssertEqual(controller.navigationOrientation, .vertical)
            XCTAssertEqual(controller.transitionStyle, reduced ? .scroll : .pageCurl)
            if !reduced { XCTAssertEqual(controller.spineLocation, .min) }
            let first = try XCTUnwrap(controller.viewControllers?.first)
            XCTAssertNil(coordinator.pageViewController(controller, viewControllerBefore: first))
            let next = try XCTUnwrap(
                coordinator.pageViewController(controller, viewControllerAfter: first) as? FlipBookHostingController
            )
            XCTAssertEqual(next.pageID, AnyHashable(20))
            XCTAssertNil(coordinator.pageViewController(controller, viewControllerAfter: next))
        }
    }

    @MainActor
    func testInteractivePagesReserveEdgeTapsWithoutDisablingDrags() throws {
        let coordinator = FlipBookReaderCoordinator<Int, Text>()
        let container = FlipBookContainerViewController()
        for enabled in [true, false, true] {
            let reader = FlipBookReader(
                pages: [10, 20].map { FlipBookPageDescriptor(id: $0, hasCompanion: false) },
                selection: .constant(20),
                configuration: FlipBookConfiguration(allowsTapToTurn: enabled),
                content: { id, _ in Text(String(id)) }
            )
            coordinator.configure(container: container, parent: reader)
            let controller = try XCTUnwrap(container.children.first as? UIPageViewController)
            let gestures = controller.gestureRecognizers
            let taps = gestures.compactMap { $0 as? UITapGestureRecognizer }
            XCTAssertFalse(taps.isEmpty)
            XCTAssertTrue(taps.allSatisfy { $0.isEnabled == enabled })
            XCTAssertTrue(gestures.contains { !($0 is UITapGestureRecognizer) && $0.isEnabled })
            let current = try XCTUnwrap(controller.viewControllers?.first as? FlipBookHostingController)
            XCTAssertEqual(current.pageID, AnyHashable(20))
        }
    }

    @MainActor
    func testHebrewScrollAndCurlUsePhysicalEdgesWithoutMirroringTheNextPageTwice() throws {
        for style in [FlipBookTransitionStyle.scroll, .pageCurl] {
            try checkHebrewSinglePage(style)
        }
    }

    @MainActor
    private func checkHebrewSinglePage(_ style: FlipBookTransitionStyle) throws {
        let coordinator = FlipBookReaderCoordinator<Int, Text>()
        let container = FlipBookContainerViewController()
        let reader = FlipBookReader(
            pages: [10, 20].map { FlipBookPageDescriptor(id: $0, hasCompanion: false) },
            selection: .constant(10),
            configuration: FlipBookConfiguration(transitionStyle: style, layoutDirection: .rightToLeft),
            content: { id, _ in Text(String(id)) }
        )
        coordinator.configure(container: container, parent: reader)

        let controller = try XCTUnwrap(container.children.first as? UIPageViewController)
        let first = try XCTUnwrap(controller.viewControllers?.first)
        XCTAssertEqual(controller.view.semanticContentAttribute, .forceLeftToRight)
        if style == .pageCurl { XCTAssertEqual(controller.spineLocation, .max) }
        XCTAssertNil(coordinator.pageViewController(controller, viewControllerAfter: first))
        let next = try XCTUnwrap(
            coordinator.pageViewController(controller, viewControllerBefore: first) as? FlipBookHostingController
        )
        XCTAssertEqual(next.pageID, AnyHashable(20))
        XCTAssertNil(coordinator.pageViewController(controller, viewControllerBefore: next))
        let previous = coordinator.pageViewController(controller, viewControllerAfter: next)
        XCTAssertEqual((previous as? FlipBookHostingController)?.pageID, AnyHashable(10))
    }

    @MainActor
    func testInterruptedGestureCannotFinishAnotherTurnOrChangeSelection() async throws {
        let container = FlipBookContainerViewController()
        let coordinator = FlipBookReaderCoordinator<Int, Text>()
        let commands = FlipBookTurnController()
        let cancellation = expectation(description: "Both gestures cancel exactly once")
        cancellation.expectedFulfillmentCount = 2
        cancellation.assertForOverFulfill = true
        var cancelled: [FlipBookTurnEvent] = []
        var selected = 20
        let reader = { (reduced: Bool) -> FlipBookReader<Int, Text> in
            FlipBookReader(
                pages: [10, 20, 30].map { FlipBookPageDescriptor(id: $0) },
                selection: Binding(get: { selected }, set: { selected = $0 }),
                configuration: .hebrew(usesSpread: reduced, reduceMotion: reduced),
                turnController: commands,
                appearance: FlipBookAppearance(accessibilityIdentifier: reduced ? "Scroll" : "Curl"),
                callbacks: FlipBookCallbacks(
                    onTurnCompleted: { _ in XCTFail("An interrupted turn must not complete") },
                    onTurnCancelled: { event in
                        cancelled.append(event)
                        cancellation.fulfill()
                    }
                ),
                content: { id, _ in Text(String(id)) }
            )
        }
        coordinator.configure(container: container, parent: reader(false))
        let old = try XCTUnwrap(container.children.first as? UIPageViewController)
        XCTAssertEqual(old.view.semanticContentAttribute, .forceLeftToRight)
        let source = try XCTUnwrap(old.viewControllers?.first)
        let next = try XCTUnwrap(coordinator.pageViewController(old, viewControllerBefore: source))
        coordinator.pageViewController(old, willTransitionTo: [next])
        commands.turnBackward(animated: false)
        XCTAssertEqual(selected, 20)

        coordinator.configure(container: container, parent: reader(true))
        let current = try assertScrollingReplacement(in: container, replacing: old)
        let visible = try XCTUnwrap(current.viewControllers?.first)
        let previous = try XCTUnwrap(coordinator.pageViewController(current, viewControllerAfter: visible))
        coordinator.pageViewController(current, willTransitionTo: [previous])
        coordinator.pageViewController(
            old, didFinishAnimating: true, previousViewControllers: [source], transitionCompleted: true)
        coordinator.pageViewController(
            current, didFinishAnimating: true, previousViewControllers: [visible], transitionCompleted: false)
        await fulfillment(of: [cancellation], timeout: 2)
        XCTAssertTrue(cancelled.allSatisfy(\.interactive))
        XCTAssertEqual(cancelled.map(\.targetIndex).sorted(), [0, 2])
        XCTAssertEqual(selected, 20)
    }

    @MainActor
    private func assertScrollingReplacement(
        in container: FlipBookContainerViewController, replacing old: UIPageViewController
    ) throws -> UIPageViewController {
        let current = try XCTUnwrap(container.children.first as? UIPageViewController)
        XCTAssertFalse(current === old)
        XCTAssertNil(old.delegate)
        XCTAssertNil(old.dataSource)
        XCTAssertEqual(current.transitionStyle, .scroll)
        XCTAssertEqual(current.view.semanticContentAttribute, .forceLeftToRight)
        XCTAssertFalse(current.isDoubleSided)
        XCTAssertEqual(container.view.accessibilityIdentifier, "Scroll")
        XCTAssertEqual(current.view.accessibilityIdentifier, "Scroll")
        return current
    }

    @MainActor
    func testReducedMotionSuppressesProgrammaticAnimationAndPublishesSelection() async throws {
        let container = FlipBookContainerViewController()
        let coordinator = FlipBookReaderCoordinator<Int, Text>()
        let commands = FlipBookTurnController()
        var completed = expectation(description: "Forward to second page")
        var selected = 10
        let reader = FlipBookReader(
            pages: [10, 20, 50].map { FlipBookPageDescriptor(id: $0) },
            selection: Binding(get: { selected }, set: { selected = $0 }),
            configuration: .hebrew(usesSpread: true, reduceMotion: true),
            turnController: commands,
            callbacks: FlipBookCallbacks(
                onTurnCompleted: { event in
                    XCTAssertEqual(event.pageID, AnyHashable(selected))
                    XCTAssertFalse(event.animated)
                    XCTAssertFalse(event.interactive)
                    completed.fulfill()
                }
            ),
            content: { id, _ in Text(String(id)) }
        )
        coordinator.configure(container: container, parent: reader)
        commands.turnForward()
        await fulfillment(of: [completed], timeout: 2)
        XCTAssertEqual(selected, 20)
        completed = expectation(description: "Back to first page")
        commands.turnBackward()
        await fulfillment(of: [completed], timeout: 2)
        XCTAssertEqual(selected, 10)
        completed = expectation(description: "Jump to stable ID")
        commands.turnToPage(id: 50)
        await fulfillment(of: [completed], timeout: 2)
        XCTAssertEqual(selected, 50)
        let controller = try XCTUnwrap(container.children.first as? UIPageViewController)
        XCTAssertEqual(controller.viewControllers?.count, 1)
        XCTAssertTrue(controller.view.isUserInteractionEnabled)
    }

    @MainActor
    func testRestoredPageIDSurvivesReorderAndRebinding() throws {
        let oldContainer = FlipBookContainerViewController()
        let oldCoordinator = FlipBookReaderCoordinator<Int, Text>()
        let container = FlipBookContainerViewController()
        let coordinator = FlipBookReaderCoordinator<Int, Text>()
        let commands = FlipBookTurnController()
        var selected = 10
        let reader = { (ids: [Int]) -> FlipBookReader<Int, Text> in
            FlipBookReader(
                pages: ids.map { FlipBookPageDescriptor(id: $0) },
                selection: Binding(get: { selected }, set: { selected = $0 }),
                configuration: .hebrew(usesSpread: false),
                turnController: commands
            ) { id, _ in Text(String(id)) }
        }
        oldCoordinator.configure(container: oldContainer, parent: reader([10, 20]))
        coordinator.configure(container: container, parent: reader([10, 20]))
        oldCoordinator.dismantle(container: oldContainer)
        commands.restore(FlipBookRestorationState(pageIndex: 1, usesSpread: true))
        XCTAssertEqual(selected, 20)
        coordinator.configure(container: container, parent: reader([20, 10]))
        let controller = try XCTUnwrap(container.children.first as? UIPageViewController)
        let hosted = try XCTUnwrap(controller.viewControllers?.first as? FlipBookHostingController)
        XCTAssertEqual(hosted.pageID, AnyHashable(20))
        XCTAssertEqual(selected, 20)
        coordinator.configure(container: container, parent: reader([10, 30]))
        let replacement = try XCTUnwrap(container.children.first as? UIPageViewController)
        let first = try XCTUnwrap(replacement.viewControllers?.first)
        let next = coordinator.pageViewController(replacement, viewControllerBefore: first)
        XCTAssertEqual((next as? FlipBookHostingController)?.pageID, AnyHashable(30))
        XCTAssertNil(coordinator.pageViewController(replacement, viewControllerAfter: hosted))
        coordinator.configure(container: container, parent: reader([]))
        XCTAssertTrue(container.children.isEmpty)
    }

    @MainActor
    func testArrowKeysMatchReadingDirection() {
        XCTAssertEqual(FlipBookLayoutDirection.rightToLeft.forwardKey.character, KeyEquivalent.leftArrow.character)
        XCTAssertEqual(FlipBookLayoutDirection.rightToLeft.backwardKey.character, KeyEquivalent.rightArrow.character)
        XCTAssertEqual(FlipBookLayoutDirection.leftToRight.forwardKey.character, KeyEquivalent.rightArrow.character)
        XCTAssertEqual(FlipBookLayoutDirection.leftToRight.backwardKey.character, KeyEquivalent.leftArrow.character)
    }
}
#endif
