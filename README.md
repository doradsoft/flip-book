# Flip Book

[![CI](https://github.com/DoradSoft/flip-book/actions/workflows/ci.yml/badge.svg)](https://github.com/DoradSoft/flip-book/actions/workflows/ci.yml?query=branch%3Amaster)
[![CD](https://github.com/DoradSoft/flip-book/actions/workflows/cd.yml/badge.svg)](https://github.com/DoradSoft/flip-book/actions/workflows/cd.yml)
[![Codecov](https://codecov.io/gh/DoradSoft/flip-book/branch/master/graph/badge.svg)](https://codecov.io/gh/DoradSoft/flip-book)
[![Codacy Grade](https://app.codacy.com/project/badge/Grade/87a9b9d4c81b49b8b49115c4ac7ec486)](https://app.codacy.com/gh/DoradSoft/flip-book/dashboard)
[![Documentation](https://img.shields.io/badge/docs-API%20Reference-blue)](https://html-flip-book.readthedocs.io/)

[![npm vanilla](https://img.shields.io/npm/v/html-flip-book-vanilla?label=vanilla)](https://www.npmjs.com/package/html-flip-book-vanilla)
[![npm react](https://img.shields.io/npm/v/html-flip-book-react?label=react)](https://www.npmjs.com/package/html-flip-book-react)

Page turns for the web, iPhone, iPad and Android. Use TypeScript or React in the browser, SwiftUI on iOS, and Kotlin with Android Views. Each implementation supports RTL and LTR reading.

**[📖 Live Demo](https://doradsoft.github.io/flip-book/)** · **[📚 API Docs](https://html-flip-book.readthedocs.io/)**

## Web installation

```bash
# Vanilla JavaScript
npm install html-flip-book-vanilla

# React
npm install html-flip-book-react
```

## Swift installation

In Xcode, add [doradsoft/flip-book](https://github.com/doradsoft/flip-book.git) as a package dependency. Select the commit marked by the desired `swift-v*` tag using **Commit**, then link the `FlipBook` product. Requires iOS or iPadOS 15 or later.

```swift
import FlipBook
import SwiftUI

struct Book: View {
    @State private var page = 1
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let showSpread: Bool

    var body: some View {
        FlipBookReader(
            pages: (1...20).map { FlipBookPageDescriptor(id: $0) },
            selection: $page,
            configuration: .hebrew(usesSpread: showSpread, reduceMotion: reduceMotion)
        ) { id, pane in
            Text(pane == .primary ? "Page \(id)" : "Notes for page \(id)")
        }
    }
}
```

Supply a stable, unique ID for each logical page. The wrapper keeps both panes paired, handles the UIKit data source and delegate, and reports completed or cancelled turns. Bind a `FlipBookTurnController` for programmatic navigation. Keep routes, saved reading positions and content in your app.

## Android installation

Use `mavenCentral()` in `dependencyResolutionManagement.repositories` and add `implementation("io.github.doradsoft:flip-book:0.1.1")` to the app dependencies. Requires Android API 24 or later.

Maven Central releases are signed with the [DoradSoft Flip Book key](https://keyserver.ubuntu.com/pks/lookup?op=get&search=0x57527E3F3147878F2E45803E53DDC53A45CFDF8C). The fingerprint is `57527E3F3147878F2E45803E53DDC53A45CFDF8C`.

<details>
<summary>Optional direct Maven repository</summary>

To use the unsigned build from the matching Kotlin release tag, add this block inside `dependencyResolutionManagement.repositories` in `settings.gradle.kts`. It limits the repository to Flip Book.

```kotlin
exclusiveContent {
    forRepository {
        maven { url = uri("https://raw.githubusercontent.com/doradsoft/flip-book/maven/") }
    }
    filter { includeModule("io.github.doradsoft", "flip-book") }
}
```

</details>

Create a reader and bind the content for each page.

```kotlin
import android.view.View
import android.widget.TextView
import io.github.doradsoft.flipbook.FlipBook
import io.github.doradsoft.flipbook.ReadingDirection

val book = FlipBook(context, pageRange = 1..20, direction = ReadingDirection.RIGHT_TO_LEFT)
book.adapter = object : FlipBook.PageAdapter {
    override fun bindPage(position: Int, recycled: View?): View =
        (recycled as? TextView ?: TextView(context)).apply { text = "Page $position" }

    override fun onPositionCommitted(position: Int) {
        // Save the new reading position here.
    }
}
book.snapTo(1)
```

The pager keeps the current page and up to two neighbors. A cancelled swipe leaves the current position unchanged. Use `snapTo` for restoration or buttons. Only completed user turns notify the adapter.

Touching a page prepares the pager for the first arrow or Page Up/Down key. A focused child or active text editor keeps its focus. Set `keyboardTurnsAllowed` to a callback that returns `false` while your app handles keys in a menu or overlay.

See [contributing](docs/guides/contributing.md) for platform tests and release conventions.

## Web features

### Core

- **RTL & LTR Support** — Horizontal flip direction for both reading directions
- **Touch & Mouse Input** — Drag pages with touch gestures or mouse
- **Velocity-based Flipping** — Fast swipes complete the flip automatically
- **Progress-based Flipping** — Partial drags complete based on progress threshold
- **Concurrent Flip Animations** — Multiple pages can flip simultaneously
- **Hover Effects** — Subtle inner-shadow preview on page edges
- **Leaves Buffer** — Performance optimization for large books (only render nearby pages)
- **Paper Fold State** — `page--angled-back` marks the reflected face during an oblique fold, allowing consumers to scope content-layer styles to that state. Straight folds and resting pages clear the marker.
- **Bookmark Providers** — Opt-in TOC and chapter tabs, or custom content, placement, ordering, and click actions. Tabs have front and back content, expand on hover, and fold with their leaf. See the [bookmark guide](docs/guides/bookmarks.md).

### React Component

- **Toolbar Components** — Pre-built navigation UI:
  - `Toolbar` — Container component
  - `PrevButton` / `NextButton` — Navigate pages
  - `FirstPageButton` / `LastPageButton` — Jump to ends
  - `PageIndicator` — Current page display
  - `FullscreenButton` — Toggle fullscreen mode
- **Imperative API** — `flipNext()`, `flipPrev()`, `flipToPage()`, `jumpToPage()`
- **Ref Handle** — Access current page index, total pages, navigation state

### Examples

- [Live Demo](https://doradsoft.github.io/flip-book/) — English (LTR), Hebrew (RTL) books, and a top-bound vertical spiral calendar

## Roadmap

- [ ] Curl animation / animated page edges
- [x] Vertical flip direction (`flipAxis: "vertical"` — top-bound spiral calendar mode; see the Vertical → Spiral Calendar demo)
- [ ] Vue component
- [ ] Angular component

## Bugs
