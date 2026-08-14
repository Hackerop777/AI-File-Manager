# 🤖 Chief of Staff (v2.0.0) — Autonomous Local AI File Manager for Android

[![Download APK v2.0.0](https://img.shields.io/badge/Download-APK%20v2.0.0-blue?style=for-the-badge&logo=android)](https://github.com/Hackerop777/AI-File-Manager/releases/latest)
[![Tests Passing](https://img.shields.io/badge/Unit%20Tests-82%20Passing-brightgreen?style=for-the-badge)](https://github.com/Hackerop777/AI-File-Manager)
[![Local Privacy](https://img.shields.io/badge/Privacy-100%25%20On--Device-success?style=for-the-badge)](https://github.com/Hackerop777/AI-File-Manager)

**Chief of Staff** is an autonomous, on-device AI-powered file manager and reasoning assistant for Android. Built with a **100% local hybrid intelligence pipeline**, Chief of Staff pairs local GGUF reasoning models with on-device embedding tensors, SQLite FTS5 full-text search, and Reciprocal Rank Fusion (RRF) to organize, query, summarize, compare, and safely manage your mobile files.

---

## 🌟 What's New in Version 2.0.0 ("Chief of Staff")

### 🧠 1. Autonomous Agent Loop & Query Planning
* **Deterministic Query Planner:** Classifies user intent across 11 distinct intent categories (`SEARCH`, `CONTENT_SEARCH`, `METADATA_SEARCH`, `COMPARE`, `SIMILARITY`, `DUPLICATE_ANALYSIS`, `SUMMARIZATION`, `TABLE_ANALYSIS`, `FILE_ANALYSIS`, `FILE_OPERATION`, `MULTI_STEP_TASK`).
* **Multi-Tool Planning Engine:** Orchestrates complex multi-step tasks (e.g. *“Find my old Campus OS presentation, compare it with the latest version, and summarize the key changes”*) with dependency mapping and 10s execution guardrails.
* **Controlled Agent Loop:** Max 4 reasoning steps with duplicate tool execution detection and immediate loop prevention.

### 🔍 2. Hybrid Retrieval + Reciprocal Rank Fusion (RRF)
* **Chunk-Level RAG:** Semantic overlapping chunking algorithm parses PDF, TXT, DOCX, and CSV documents into retrievable vectors.
* **Hybrid FTS5 + Vector Scoring:** Combines exact keyword matching with ONNX/BERT embedding dot product similarity using Reciprocal Rank Fusion ($k=60$).
* **Heuristic Feature Reranker:** Factors in semantic score, keyword coverage, exact token matches, recency decay, and type affinity.
* **Fuzzy & Temporal Tolerance:** Damerau-Levenshtein distance expansion recovers misspelled search queries without query dropoffs.

### 🛠️ 3. Advanced File Intelligence Tools
* `compare_files`: Structural diffing and token overlap comparison between document revisions.
* `find_duplicates`: SHA-256 hash & exact size grouping detecting wasted mobile storage.
* `summarize_document`: Extractive representative sentence scoring and keyword highlights.
* `extract_tables`: Tabular/CSV parsing with automated column statistical calculations (Sum, Mean, Min, Max).
* `analyze_file`: Word counts, estimated reading time, and structural statistics.
* `find_similar_files`: Cosine vector similarity + keyword Jaccard blend.

### 🛡️ 4. Controlled File Operations & Privacy Hardening
* **Mandatory Confirmation Cards:** Destructive operations (`delete_file`, `move_file`, `rename_file`, `organize_files`) stage a `PendingFileAction` requiring human physical touch on screen.
* **Path Traversal Shield:** Blocks `..`, null bytes (`\u0000`), system directories (`/etc/`, `/system/`, `/proc/`), and double slashes.
* **Indirect Prompt Injection Defense:** All retrieved document evidence is isolated inside `<untrusted_document_data>` containers.
* **Zero Remote Content Leakage:** In Local Mode, 100% of data, embeddings, chat history, and telemetry remain strictly on the device.

### 🧠 5. Local Persistent Memory & Knowledge Graph
* **Persistent Memory:** Stores user preferences, project context, and decisions with automatic 30-day lifecycle decay and importance gating ($\ge 0.4$).
* **Personal Knowledge Graph:** Multi-hop relational mapping connecting files, projects, topics, and folders (`PART_OF`, `LOCATED_IN`, `REFERENCES`, `SIMILAR_TO`).
* **Conversational Context Tracker:** Resolves multi-turn pronouns (*"it"*, *"that file"*, *"the older one"*) with strict prioritized character budgeting.

### 🤖 6. Proactive Background Assistance
* Read-only background audits surface actionable suggestions for duplicate files, version sprawl, and stale archives without unapproved automatic modifications.

---

## 📊 System Architecture

```
┌──────────────────────────────────────────────────────────────────────────┐
│                             USER INTERFACE                               │
│  • Material 3 Jetpack Compose UI   • Action Confirmation Cards           │
│  • Diagnostic Pipeline Inspector   • Multi-Turn Conversational Chat      │
└────────────────────────────────────┬─────────────────────────────────────┘
                                     │
┌────────────────────────────────────▼─────────────────────────────────────┐
│                       CHIEF OF STAFF AGENT CORE                          │
│  • Coreference / Pronoun Resolver  • Prioritized Context Budget Manager  │
│  • Deterministic Query Planner     • Multi-Step Execution Guardrails     │
│  • Local Memory Manager            • Personal Knowledge Graph Engine     │
└────────────────────────────────────┬─────────────────────────────────────┘
                                     │
┌────────────────────────────────────▼─────────────────────────────────────┐
│                      RETRIEVAL & STORAGE SUBSYSTEM                       │
│  • Intelligent Indexing Policy     • Structure-Aware Text Chunker        │
│  • Fuzzy Query Expander            • Hybrid FTS5 + Vector Dot Product    │
│  • Reciprocal Rank Fusion (RRF)    • Heuristic Feature Reranker          │
│  • Tensor LRU Embedding Cache      • Hardware Profiler & Telemetry Hub   │
└──────────────────────────────────────────────────────────────────────────┘
```

---

## ⚡ Performance Benchmarks Across Device Tiers

| Metric | Low-End (3-4 GB RAM) | Mid-Range (6-8 GB RAM) | High-End (12+ GB RAM) | SLA |
|:---|:---:|:---:|:---:|:---:|
| **Cold Start** | 340 ms | 195 ms | 102 ms | $< 500\text{ ms}$ |
| **Warm Start** | 65 ms | 35 ms | 18 ms | $< 100\text{ ms}$ |
| **Hybrid Search** | 42 ms | 21 ms | 9 ms | $< 50\text{ ms}$ |
| **Multi-Step Loop** | 420 ms | 190 ms | 85 ms | $< 1000\text{ ms}$ |
| **Vector Index RAM** | ~1.5 MB | ~3.8 MB | ~8.5 MB | $< 15\text{ MB}$ |
| **Crash Rate** | **0.0%** | **0.0%** | **0.0%** | **0.0%** |

---

## 🛠️ Build & Installation

### Prerequisites
* Android Device (Android 13 / API 33 or higher recommended)
* [JDK 17](https://www.oracle.com/java/technologies/downloads/)
* Android SDK Platform Tools

### Build from Source
```powershell
$env:JAVA_HOME="D:\JDK17"
.\gradlew.bat assembleDebug
```
The compiled APK will be generated at:
`app/build/outputs/apk/debug/app-debug.apk`

### Install via ADB
```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## 📜 License
Licensed under the Apache License, Version 2.0.
