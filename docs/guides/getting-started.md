# Getting Started

## Installation

```bash
# React (includes vanilla as dependency)
npm install html-flip-book-react

# Vanilla JavaScript only
npm install html-flip-book-vanilla
```

## Quick Start with React

Pass an array of React nodes. The component creates the `.page` containers and uses the height of its parent.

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
        <FlipBook ref={book} className="my-book" pages={pages} direction="ltr" />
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

## Quick Start with Vanilla JavaScript

Give the container a height. The core reads the page elements already inside it.

```html
<div id="book" style="height: 70vh">
  <div class="page">Cover</div>
  <div class="page">Chapter one</div>
  <div class="page">Chapter two</div>
  <div class="page">Back cover</div>
</div>
```

```javascript
import { FlipBook } from "html-flip-book-vanilla";
import "html-flip-book-vanilla/style.css";

const host = document.getElementById("book");
const book = new FlipBook({ pagesCount: host.children.length, direction: "ltr" });
book.render(host);
```

```javascript
await book.flipNext();
await book.flipPrev();
await book.flipToPage(2);
book.jumpToPage(0); // instant, no animation
```

## Browser History and Downloads

- **History** (`enableHistory`, on by default): the book keeps the URL in sync while
  flipping using the built-in hash mapper — routes look like `#page/4` (or the
  page's semantic name when `pageSemantics` is set, e.g. `#page/%D7%92`). Back/Forward
  restores pages, and opening a deep link jumps straight to the named page. Pass your
  own `historyMapper` to customize the route scheme, or `enableHistory: false` to
  disable URL writes entirely.
- **Download** (`enableDownload`, on by default): `getDownloadConfig()` falls back to a
  built-in config whose "entire book" and "page range" handlers export a JSON index of
  the book's pages (`pageIndex`, `semanticName`, `title`). Pass your own
  `downloadConfig` for richer formats (e.g. PDF), or `enableDownload: false` to
  disable.

## Styling

Import the library styles — one entry point covers everything (pages, folds,
covers, scrollports, bookmarks, TOC and toolbar):

```typescript
// React consumers — complete stylesheet, no vanilla import needed
import 'html-flip-book-react/styles.css';

// Vanilla-only consumers
import 'html-flip-book-vanilla/style.css';
```

Add your own styles:

```css
.my-book {
  width: 100%;
  max-width: 800px;
  aspect-ratio: 4 / 3;
}

.page {
  padding: 20px;
  background: white;
}
```

During an oblique fold, `.page--angled-back` marks the reflected face. Use it to style that face until the page straightens or comes to rest.

Page shading (hover shadows, edge highlights and fold shading) paints through
each page's `::before`/`::after` overlays. They sit above positioned, opaque
page content at `z-index: var(--flipbook-shading-z-index, 10)` and never
intercept input. Raise the variable only if your content intentionally covers
the shading.
