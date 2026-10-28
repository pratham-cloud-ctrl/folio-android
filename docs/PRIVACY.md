# Folio privacy policy draft

This draft describes the current implementation. The product owner must add their legal identity, support contact and publication date before using it as a store policy.

Folio is a local PDF reader. It has no account, advertising, analytics SDK or internet permission. Document operations happen on the device. The app developer does not receive document contents or usage reports from this implementation.

The app copies files you select into its private library. You may also choose a folder to import PDFs. It stores local document names, file sizes, page counts, reading progress, favorites, collection names, bookmarks, reading preferences and editing drafts. The source files you imported from are not modified by Folio. Uninstalling the app or clearing its data removes its private library; save important copies outside the app first.

Version 0.2 also remembers local writing-style/color preferences and embeds editable Folio annotation properties in saved PDF comments. Read aloud uses the Android speech engine with a voice that advertises installed offline support; Folio rejects network-required voices and does not provide its own cloud speech service. External document links open another app only after confirmation. Cropping changes the visible page boundary; it does not remove hidden content. Encrypted edits may use incremental PDF revisions, so previous contents are not securely erased.

Opening a password-protected PDF uses the password for the current session. Passwords are not persisted. A decrypted reading copy may temporarily exist in private cache. It is removed when the reading session closes, and leftover session cache is cleared on a later startup. Android backup is disabled in the manifest, subject to device/OEM behavior. Folio does not guarantee forensic secure erasure or security on compromised devices.

Choosing Share, Save to device, Print, or camera capture invokes Android and/or another app you select. Those providers, services and apps have their own privacy practices. Sharing grants access to the chosen PDF. Folio does not control a receiving app's retention or network behavior.

Remove from library deletes the local copy and its local bookmarks/draft. Exports and files already shared with other apps remain in their chosen locations. Development builds can create a public sample PDF and local diagnostic results; those diagnostics are not transmitted to the developer.
