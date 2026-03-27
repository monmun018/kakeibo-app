# Documentation Overview

## Purpose
- Provide a clean entry point to the repository documentation.
- Separate business-facing documents from technical design documents.
- Preserve important legacy content through explicit mapping and archive references.

## Scope
- This folder explains how the new documentation set is organized.
- It is the first place to start when reading or updating docs.

## Structure
- `document-map.md`
  - Maps old documents to the new canonical documents.
  - Records which files were merged, split, archived, or deleted.
- `../10_business`
  - Business domain, workflows, user-facing behavior, rules, glossary, and known product gaps.
- `../20_technical`
  - Architecture, backend/frontend design, APIs, operations, and technical debt.
- `../90_archive`
  - Legacy documents kept for traceability after the new canonical docs were created.

## Reading Order
1. Read [document-map.md](document-map.md).
2. Read [README.md](../10_business/README.md) under business docs.
3. Read [README.md](../20_technical/README.md) under technical docs.

## Related Documents
- [README.md](../10_business/README.md)
- [README.md](../20_technical/README.md)
