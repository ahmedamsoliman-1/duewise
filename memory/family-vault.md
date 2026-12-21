---
title: Family vault
tags: [duewise, documents, family, d3]
updated: 2026-12-16
---

# Family vault

- 2026-12-16: Replaced `/family` with a two-view Family Vault hub: interactive D3 document/event tree plus the original member CRUD under a “People” tab. Chose `d3-hierarchy` + `d3-shape` only (React-rendered SVG) rather than full D3 to keep SSR, bundle size and interaction state simple.
- 2026-12-16: No Firestore changes needed; documents and life events already carry `familyMemberId`, and the existing `__self__` sentinel means “Me”. Unknown/deleted member references are bucketed under “Unassigned” rather than hidden.
- 2026-12-16: Dossier drawer opens files with `/api/storage/read-url` and downloads with `/api/storage/download-url`, preserving private storage semantics; expiry highlight window is 60 days.
- 2026-12-16: Local environment note: `/usr/local/bin/node` is an old x86_64 binary on an arm64 Mac. Use the nvm arm64 Node (`~/.nvm/versions/node/v24.23.0/bin`) first on PATH for npm/build/dev rather than editing global config.
