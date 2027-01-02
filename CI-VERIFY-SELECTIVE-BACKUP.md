# Selective backup and appearance verification

This change set adds a dedicated item-selection flow for contacts, photos, videos, audio, installed applications, and user-picked documents.

- Media rows show thumbnails; tapping a preview opens the item with an installed viewer.
- Application rows show installed app icons, labels, and package IDs.
- The user can select individual entries or toggle all entries before creating the archive.
- Only selected entries are written to the resulting backup.
- The logo view removes the edge-connected background during rendering.
- Light and dark appearance modes now use matching surface, text, navigation, and status-bar contrast.

Validation required: run Android ARM64 debug build against the current PR head. A successful build validates compilation, not visual behavior on a physical device.
