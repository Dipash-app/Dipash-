# EPUB editor

A web app for changing EPUB books. It runs in the browser: books are never uploaded. There is no build step.

Run it with `python3 -m http.server` in this folder, then open http://localhost:8000.

| File | What it does |
|---|---|
| `epub.js` | The engine: opens, changes, checks and writes EPUB 2 and 3 books |
| `app.js` | The interface |
| `sample.js` | The sample book shown at first start |
| `vendor/jszip.min.js` | JSZip 3, for reading and writing the EPUB's zip |

## Tests

They need Node and Playwright, and write books and screenshots to the folder you name:

    node test/run.cjs OUT
    node test/tools.cjs OUT

Run [EPUBCheck](https://github.com/w3c/epubcheck) on the saved books. The `old-in`, `appended`, `evil` and `drm` books are broken on purpose, or contain a broken book.

## Limits

- Copy-protected (DRM) books are refused.
- An EPUB has no fixed pages unless it has a fixed layout. The Pages view shows where pages fall at a chosen screen size, and removes the text on them.
