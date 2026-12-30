import FlipBook
import SwiftUI

@main
struct GestureApp: App {
    private let hebrew = !CommandLine.arguments.contains("--english")
    private let curl = CommandLine.arguments.contains("--curl")
    private let vertical = CommandLine.arguments.contains("--vertical")
    private let pages: [FlipBookPageDescriptor<Int>]
    @State private var selection: Int
    @State private var completedTurns = 0
    @State private var taps = 0

    init() {
        let calendar = CommandLine.arguments.contains("--calendar")
        let count = calendar ? 12 : 2
        pages = (0..<count).map { FlipBookPageDescriptor(id: $0, hasCompanion: false) }
        _selection = State(initialValue: calendar ? 5 : 0)
    }

    var body: some Scene {
        WindowGroup {
            VStack {
                FlipBookReader(
                    pages: pages,
                    selection: $selection,
                    configuration: FlipBookConfiguration(
                        transitionStyle: curl ? .pageCurl : .scroll,
                        layoutDirection: hebrew ? .rightToLeft : .leftToRight,
                        allowsTapToTurn: !curl,
                        axis: vertical ? .vertical : .horizontal
                    ),
                    appearance: FlipBookAppearance(accessibilityIdentifier: "reader"),
                    callbacks: FlipBookCallbacks(onTurnCompleted: { _ in completedTurns += 1 })
                ) { page, _ in
                    Text(verbatim: "Page \(page)")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .contentShape(Rectangle())
                        .onTapGesture { taps += 1 }
                }
                Text(verbatim: "Taps \(taps)").accessibilityIdentifier("taps")
                Text(verbatim: "Selection \(selection), turns \(completedTurns)")
                    .accessibilityIdentifier("position")
            }
            .environment(\.layoutDirection, hebrew ? .rightToLeft : .leftToRight)
            .environment(\.locale, Locale(identifier: hebrew ? "he_IL" : "en_US"))
        }
    }
}
