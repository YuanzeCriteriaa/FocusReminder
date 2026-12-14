---
name: design-grilling-workflow
description: User prefers multi-round grilling with clickable options before implementation; do not write code until explicitly confirmed.
metadata:
  node_type: memory
  type: feedback
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

The user repeatedly invokes `/grilling` or `/grill-me` and asks for feasibility, gaps, and optimizations before coding. They answer via clickable AskUserQuestion options, often using "Other" to refine a decision.

**Why:** They want shared understanding and to avoid rework; they explicitly said “先不要写代码，再想想有什么功能或者不足和优化空间.”

**How to apply:** Map decisions into rounds; ask at most 4 questions per round with the recommended option first; gather facts yourself (filesystem, API/Maven checks) instead of asking; do not start code or rewrite design docs until they confirm. When they say no code, discuss/design only; docs require explicit confirmation.
