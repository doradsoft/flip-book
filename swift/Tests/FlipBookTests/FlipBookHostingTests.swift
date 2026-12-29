#if canImport(UIKit)
import SwiftUI
import UIKit
import XCTest

@testable import FlipBook

private struct PaneProbe: UIViewRepresentable {
    final class Marker: UIView {
        var textDirection: LayoutDirection?
    }

    let marker: Marker

    func makeUIView(context: Context) -> Marker { marker }

    func updateUIView(_ view: Marker, context: Context) {
        view.textDirection = context.environment.layoutDirection
    }
}

final class FlipBookHostingTests: XCTestCase {
    @MainActor
    func testSwiftUISelectionUpdateTurnsTheMountedReaderAndRemovalDisconnectsCommands() async {
        let commands = FlipBookTurnController()
        let mounted = expectation(description: "Initial page published")
        let turned = expectation(description: "External selection completed")
        let replaced = expectation(description: "Replacement appeared")
        let callbacks = FlipBookCallbacks(
            onTurnCompleted: { event in
                XCTAssertEqual(event.sourceIndex, 0)
                XCTAssertEqual(event.pageID, AnyHashable(20))
                XCTAssertFalse(event.animated)
                turned.fulfill()
            },
            onRestorationStateChange: { state in
                if state.pageIndex == 0 { mounted.fulfill() }
            },
            onStateRestored: { _ in XCTFail("A removed reader must ignore commands") }
        )
        func reader(selected: Int) -> AnyView {
            AnyView(
                FlipBookReader(
                    pages: [10, 20].map { FlipBookPageDescriptor(id: $0) },
                    selection: .constant(selected),
                    configuration: .hebrew(usesSpread: true, reduceMotion: true),
                    turnController: commands,
                    callbacks: callbacks
                ) { id, pane in Text("\(id) \(pane.rawValue)") }
            )
        }

        let host = UIHostingController(rootView: reader(selected: 10))
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 600, height: 400))
        window.rootViewController = host
        window.isHidden = false
        defer { window.isHidden = true }
        host.view.layoutIfNeeded()
        await fulfillment(of: [mounted], timeout: 2)

        host.rootView = reader(selected: 20)
        host.view.layoutIfNeeded()
        await fulfillment(of: [turned], timeout: 2)

        host.rootView = AnyView(Color.clear.onAppear { replaced.fulfill() })
        host.view.layoutIfNeeded()
        await fulfillment(of: [replaced], timeout: 2)
        commands.restore(FlipBookRestorationState(pageIndex: 0, usesSpread: true))
    }

    @MainActor
    func testScrollingSpreadKeepsPhysicalSidesAndTextDirectionEvenWithAnEmptyPane() {
        for direction in [FlipBookLayoutDirection.rightToLeft, .leftToRight] {
            for hasCompanion in [true, false] {
                let primary = PaneProbe.Marker()
                let companion = PaneProbe.Marker()
                let spread = FlipBookSpreadComposite(
                    layoutDirection: direction,
                    companion: hasCompanion ? PaneProbe(marker: companion) : nil,
                    primary: PaneProbe(marker: primary)
                )
                let host = UIHostingController(rootView: spread)
                host.view.frame = CGRect(x: 0, y: 0, width: 600, height: 400)
                host.view.layoutIfNeeded()

                let rtl = direction == .rightToLeft
                let expected: LayoutDirection = rtl ? .rightToLeft : .leftToRight
                let primaryX = primary.convert(primary.bounds, to: host.view).midX
                XCTAssertEqual(primary.textDirection, expected)
                XCTAssertEqual(primaryX, rtl ? 450 : 150, accuracy: 2)
                if hasCompanion {
                    let companionX = companion.convert(companion.bounds, to: host.view).midX
                    XCTAssertEqual(companion.textDirection, expected)
                    XCTAssertEqual(companionX, rtl ? 150 : 450, accuracy: 2)
                }
            }
        }
    }
}
#endif
