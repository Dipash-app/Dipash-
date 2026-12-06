# Core tests (Linux)

The Core folder and these tests build with SwiftPM and swift-crypto (CryptoKit's API on Linux). A package that
links `Dipash/Core` and `CoreTests` into one executable target, depending on `swift-crypto`'s `Crypto` product, runs
them: `swift build -c release && .build/release/CoreTests`.

`Vectors.swift` was made by Dipash for Android's crypto (Java), so the iPhone code is checked against it byte for byte.

Interop with Android's real Connect code: run `CoreTests interop <dir>` and, at the same time, Android's
`InteropTest` with `DIPASH_INTEROP_DIR=<dir>`; each side pairs with the other and sends a setup.
