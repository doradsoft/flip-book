import FlipBook
import SwiftUI

@main
struct GestureApp: App {
    private let hebrew = !CommandLine.arguments.contains("--english")
    private let pages: [FlipBookPageDescriptor<Int>]
    @State private var selection: Int
    @State private var completedTurns = 0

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
                        transitionStyle: .scroll,
                        layoutDirection: hebrew ? .rightToLeft : .leftToRight
                    ),
                    appearance: FlipBookAppearance(accessibilityIdentifier: "reader"),
                    callbacks: FlipBookCallbacks(onTurnCompleted: { _ in completedTurns += 1 })
                ) { page, _ in
                    Text(verbatim: "Page \(page)")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                Text(verbatim: "Selection \(selection), turns \(completedTurns)")
                    .accessibilityIdentifier("position")
            }
            .environment(\.layoutDirection, hebrew ? .rightToLeft : .leftToRight)
            .environment(\.locale, Locale(identifier: hebrew ? "he_IL" : "en_US"))
        }
    }
}
