# Flip Book

Build a reader for the web, iPhone, iPad or Android. Flip Book handles page turns in both reading directions. Your app supplies the content and decides where to save the reader’s place.

**[Try the English book](https://doradsoft.github.io/flip-book/?example=ltr-comprehensive)** · [Hebrew book](https://doradsoft.github.io/flip-book/?example=rtl-comprehensive) · [Spiral calendar](https://doradsoft.github.io/flip-book/?example=vertical-calendar) · [Web API](https://html-flip-book.readthedocs.io/en/latest/)

## Project status

| Platform | Coverage on master | Packages and checks |
| --- | --- | --- |
| All platforms | [![Combined coverage](https://codecov.io/gh/doradsoft/flip-book/branch/master/graph/badge.svg)](https://app.codecov.io/gh/doradsoft/flip-book) | [![Continuous integration](https://github.com/doradsoft/flip-book/actions/workflows/ci.yml/badge.svg?branch=master)](https://github.com/doradsoft/flip-book/actions/workflows/ci.yml?query=branch%3Amaster) [![Web publishing](https://github.com/doradsoft/flip-book/actions/workflows/cd.yml/badge.svg)](https://github.com/doradsoft/flip-book/actions/workflows/cd.yml) [![Code quality](https://app.codacy.com/project/badge/Grade/87a9b9d4c81b49b8b49115c4ac7ec486)](https://app.codacy.com/gh/doradsoft/flip-book/dashboard) |
| [Web core](#vanilla-javascript) | [![Vanilla JS coverage](https://codecov.io/gh/doradsoft/flip-book/branch/master/graph/badge.svg?flag=base)](https://app.codecov.io/gh/doradsoft/flip-book?flags%5B0%5D=base) | [![Vanilla npm version](https://img.shields.io/npm/v/html-flip-book-vanilla?label=npm)](https://www.npmjs.com/package/html-flip-book-vanilla) |
| [React](#react) | [![React coverage](https://codecov.io/gh/doradsoft/flip-book/branch/master/graph/badge.svg?flag=react)](https://app.codecov.io/gh/doradsoft/flip-book?flags%5B0%5D=react) | [![React npm version](https://img.shields.io/npm/v/html-flip-book-react?label=npm)](https://www.npmjs.com/package/html-flip-book-react) |
| [iPhone and iPad](#swiftui) | [![Swift coverage](https://codecov.io/gh/doradsoft/flip-book/branch/master/graph/badge.svg?flag=swift)](https://app.codecov.io/gh/doradsoft/flip-book?flags%5B0%5D=swift) | [![Swift package version](https://img.shields.io/github/v/release/doradsoft/flip-book?label=SwiftPM)](https://github.com/doradsoft/flip-book/releases/latest) |
| [Android](#kotlin) | [![Android unit coverage](https://codecov.io/gh/doradsoft/flip-book/branch/master/graph/badge.svg?flag=kotlin)](https://app.codecov.io/gh/doradsoft/flip-book?flags%5B0%5D=kotlin) | [![Android Maven version](https://img.shields.io/maven-central/v/io.github.doradsoft/flip-book?label=Maven%20Central)](https://central.sonatype.com/artifact/io.github.doradsoft/flip-book) |

Select a coverage badge to inspect the source files in Codecov. Web coverage combines unit and browser tests. Swift combines iPhone and iPad simulator runs. Android counts JVM tests, including Robolectric tests of the pager view. Unchanged modules keep their last report. [How to reproduce the reports](docs/guides/contributing.md#coverage).

## Choose a reader

| Library | Requirements | Page model |
| --- | --- | --- |
| [Web core](https://github.com/doradsoft/flip-book/tree/master/base/src/) | JavaScript or TypeScript in a browser | Supply one `.page` element per page. Turn leaves horizontally or flip a top-bound calendar vertically. |
| [React](https://github.com/doradsoft/flip-book/tree/master/react/src/) | React 18 or 19 | Pass an array of React nodes to `FlipBook` and connect a toolbar through a ref. |
| [Swift](https://github.com/doradsoft/flip-book/tree/master/swift/Sources/FlipBook/) | Swift 5.9+, iOS or iPadOS 15+ | Bind a stable page ID. Show one pane or pair the primary page with a companion view. |
| [Kotlin](https://github.com/doradsoft/flip-book/tree/master/kotlin/src/main/kotlin/io/github/doradsoft/flipbook/) | Android Views, API 24+ | Bind an inclusive range of positions. The pager keeps the current view and up to two neighbors attached. |

## React

Install `html-flip-book-react` with npm, Bun or your preferred package manager. It includes the vanilla core as a dependency.

```sh
npm install html-flip-book-react
```

```tsx
import { useRef } from "react";
import { FlipBook, type FlipBookHandle } from "html-flip-book-react";
import { Toolbar, PrevButton, PageIndicator, NextButton } from "html-flip-book-react/toolbar";
import "html-flip-book-react/styles.css";

export default function Reader() {
  const book = useRef<FlipBookHandle>(null);
  const pages = ["Cover", "Chapter one", "Chapter two", "Back cover"];

  return (
    <>
      <div style={{ height: "70vh" }}>
        <FlipBook ref={book} className="reader" pages={pages} direction="ltr" />
      </div>
      <Toolbar flipBookRef={book}>
        <PrevButton />
        <PageIndicator />
        <NextButton />
      </Toolbar>
    </>
  );
}
```

For a right-to-left book, set `direction="rtl"` on both components. For a calendar, set `flipAxis="vertical"` on the book. The toolbar can include first and last page buttons, fullscreen, bookmarks and download controls.

## Vanilla JavaScript

```sh
npm install html-flip-book-vanilla
```

Give the container a height. The core reads the page elements already inside it.

```html
<div id="book" style="height: 70vh">
  <div class="page">Cover</div>
  <div class="page">Chapter one</div>
  <div class="page">Chapter two</div>
  <div class="page">Back cover</div>
</div>
```

```js
import { FlipBook } from "html-flip-book-vanilla";
import "html-flip-book-vanilla/style.css";

const host = document.getElementById("book");
const book = new FlipBook({ pagesCount: host.children.length, direction: "ltr" });
book.render(host);
```

Call `flipNext()`, `flipPrev()` or `flipToPage(index)` for animated navigation. Use `jumpToPage(index)` for an immediate move and `destroy()` when removing the book. Web page indices start at zero. React exposes the same navigation methods through `book.current`.

Readers can drag with a mouse or swipe on a touch screen. The web core uses drag distance and speed to decide whether to finish a turn. For large books, use `leavesBuffer` to limit nearby page work. [Bookmarks](docs/guides/bookmarks.md) can move with the page.

In a Vanilla reader with its own pointer handlers, set `externalGestures: true` and call `dragPage(start, current)` with viewport coordinates in CSS pixels. Pass `{ x, y }` points for the original press and each movement. Call `endPageDrag(true)` to finish or `endPageDrag(false)` to cancel. The host handles tap suppression after a drag.

- [Scrollable pages](docs/guides/page-scrollbars.md) show how to scroll long content without turning a page.
- [History and downloads](docs/guides/getting-started.md#browser-history-and-downloads) cover deep links and custom exports.
- [Web examples](docs/guides/examples.md) show how to customize controls and build a calendar.

## SwiftUI

In Xcode, add `https://github.com/doradsoft/flip-book.git` as a package dependency. Choose **Exact Version**, enter `0.1.4` and link `FlipBook`.

```swift
// Package.swift dependency
.package(url: "https://github.com/doradsoft/flip-book.git", exact: "0.1.4")
```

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

`FlipBookReader` wraps `UIPageViewController`. It handles physical page ordering, cancelled gestures and the switch from a page curl to scrolling when Reduce Motion is enabled. The host decides when a spread fits. Use `FlipBookTurnController` to drive turns from your own controls.

For a Hebrew scrolling reader, use `FlipBookConfiguration(transitionStyle: .scroll, layoutDirection: .rightToLeft)`. Keep pages in reading order. Drag right to advance and left to go back. A cancelled drag leaves the selection unchanged.

For a top-bound calendar set `axis: .vertical` on `FlipBookConfiguration`. Swiping up advances the month in either text direction. With `transitionStyle: .pageCurl`, set `allowsTapToTurn: false` to let dates at the edge of the sheet receive taps while keeping interactive curls.

## Kotlin

Compile against Android SDK 37.1 or newer (`compileSdk = 37` and `compileSdkMinor = 1` for 37.1). Enable `mavenCentral()` in `settings.gradle.kts` and add the signed library to your app module.

```kotlin
dependencies {
    implementation("io.github.doradsoft:flip-book:0.1.4")
}
```

```kotlin
import android.content.Context
import android.view.View
import android.widget.TextView
import io.github.doradsoft.flipbook.FlipBook

fun reader(context: Context, save: (Int) -> Unit): FlipBook {
    val book = FlipBook.rightBound(context, pageRange = 1..20)
    book.transitionStyle = FlipBook.TransitionStyle.PAGE_CURL
    book.adapter = object : FlipBook.PageAdapter {
        override fun bindPage(position: Int, recycled: View?): View =
            (recycled as? TextView ?: TextView(context)).apply { text = "Page $position" }

        override fun onPositionCommitted(position: Int) = save(position)
    }
    book.snapTo(1)
    return book
}
```

Add the returned view to your layout. In a right-bound Hebrew book, drag right to pull the next page in from the left, or press the left arrow. Page Down advances in every mode.

Android defaults to `SCROLL`. With `PAGE_CURL`, drag anywhere on the page to lift a sheet and reveal its reverse over the next page. Arrow keys and Page Up or Page Down turn the same sheet. The reader uses the live page views, so a tap still reaches interactive content. When system animations are off, a drag follows the finger and release settles immediately.

| Reader | Drag to advance | Arrow to advance |
| --- | --- | --- |
| `FlipBook.rightBound(context, 1..20)` | Right | Left |
| `FlipBook(context, 1..20, ReadingDirection.RIGHT_TO_LEFT)` | Left | Left |
| `FlipBook(context, 1..20, ReadingDirection.LEFT_TO_RIGHT)` | Right | Right |

Only completed touch and keyboard turns call `onPositionCommitted`. A cancelled swipe preserves the current page. Use `snapTo` to restore a position without triggering another save. To reserve the arrow and page keys while an overlay is visible, set `book.keyboardTurnsAllowed = { !overlayVisible }`.

## Development and releases

Starting with `0.1.4`, both [npm packages](https://github.com/doradsoft/flip-book/actions/workflows/cd.yml), Swift Package Manager and Maven Central share one [release version](https://github.com/doradsoft/flip-book/releases/latest). A library change on `master` runs all three platform suites before CI tags the tested commit. Demo-only changes update GitHub Pages without publishing packages.

- [Build, test and publish](docs/guides/contributing.md) · [Web architecture](docs/architecture.md) · [Performance benchmarks](docs/perf-benchmarks.md)
- [Changelog](CHANGELOG.md) · [Report a problem](https://github.com/doradsoft/flip-book/issues/new) · [MIT license](license)
