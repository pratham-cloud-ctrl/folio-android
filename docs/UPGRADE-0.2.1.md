# Folio 0.2.1 — interface polish

28 October 2026. This patch keeps the offline feature set of 0.2 and improves everyday use. It remains a development preview; the [consumer release gates](RELEASE.md) still apply.

- Clear search labels, collection/name matching, a search keyboard action, and helpful empty states with recovery actions.
- More room for long document titles and collection names, larger action targets and a simplified layout at large font sizes.
- Consistent warm and forest surfaces, readable secondary text and a more useful resume card.
- Read mode stays reachable while scrolling through annotation tools. Editor actions adapt to large text, and brush controls provide clearer selected-color and preview feedback.
- The workbench groups tools by Pages & layout, Create & annotate, Export, and Privacy & size. Narrow phones use two columns at normal text sizes and wider cards with large text.
- Open With/Share requests wait for the current operation and survive activity recreation instead of being silently discarded.
- Portable build instructions, an isolated Folio repository, verified Gradle distribution checksum, and CI covering optimized builds, local tests, lint and device-test compilation.

## Verification

Current checks are recorded in [VALIDATION-0.2.1.md](VALIDATION-0.2.1.md). Earlier 0.2 evidence remains in [VALIDATION.md](VALIDATION.md). Screenshots use generated guide pages only.

The original source remains the owner's work product. Third-party licenses and notices are retained; no new license for the original app has been assigned. No phone installation is part of this polish/GitHub task.
