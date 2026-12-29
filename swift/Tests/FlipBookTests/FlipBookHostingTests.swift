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
    private func show(_ host: UIViewController) -> UIWindow {
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 600, height: 400))
        window.rootViewController = host
        window.isHidden = false
        host.view.layoutIfNeeded()
        return window
    }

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
        let window = show(host)
        defer { window.isHidden = true }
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
    func testScrollingSpreadKeepsPhysicalSidesAndTextDirectionEvenWithAnEmptyPane() async {
        for direction in [FlipBookLayoutDirection.rightToLeft, .leftToRight] {
            for hasCompanion in [true, false] {
                let appeared = expectation(description: "Spread \(direction), companion \(hasCompanion)")
                let primary = PaneProbe.Marker()
                let companion = PaneProbe.Marker()
                let spread = FlipBookSpreadComposite(
                    layoutDirection: direction,
                    companion: hasCompanion ? PaneProbe(marker: companion).frame(width: 10, height: 10) : nil,
                    primary: PaneProbe(marker: primary).frame(width: 10, height: 10)
                )
                .ignoresSafeArea()
                .onAppear { appeared.fulfill() }
                let host = UIHostingController(rootView: spread)
                let window = show(host)
                defer { window.isHidden = true }
                await fulfillment(of: [appeared], timeout: 2)
                host.view.layoutIfNeeded()

                let rtl = direction == .rightToLeft
                let expected: LayoutDirection = rtl ? .rightToLeft : .leftToRight
                let width = host.view.bounds.width
                let primaryX = primary.convert(primary.bounds, to: host.view).midX
                XCTAssertTrue(primary.window === window)
                XCTAssertEqual(primary.textDirection, expected)
                XCTAssertEqual(primaryX, width * (rtl ? 0.75 : 0.25), accuracy: 2)
                if hasCompanion {
                    let companionX = companion.convert(companion.bounds, to: host.view).midX
                    XCTAssertTrue(companion.window === window)
                    XCTAssertEqual(companion.textDirection, expected)
                    XCTAssertEqual(companionX, width * (rtl ? 0.25 : 0.75), accuracy: 2)
                }
            }
        }
    }
}
#endif
