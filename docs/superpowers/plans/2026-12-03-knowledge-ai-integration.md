# Knowledge AI Integration Implementation Plan

> Execute incrementally in the existing service; the approved design is the authority for scope and compatibility.

**Goal:** Integrate the generic capabilities of the new service without removing existing platform functionality.

**Architecture:** Retain the current project structure and adapt each capability and its dependencies into existing components. Preserve project permissions, existing APIs, meeting tools, and user changes.

**Tech Stack:** Java 17, Spring Boot, MyBatis-Plus, MySQL, Milvus and existing framework modules.

**Spec:** `docs/superpowers/specs/2026-12-03-knowledge-ai-integration-design.md`

## Global Constraints

- Exclude Autophix complaint features, external service dependencies, and deployment secrets.
- Supply database migrations and update the authoritative complete schema; never execute migrations automatically.
- Add behavioral tests before new logic; preserve access control and prevent concurrent or stale task completion.

## Review Focus

- Project-scoped documents must remain unavailable to users in other projects in every retrieval and preview path.
- Background task threads must never retain a previous user's context, including on failure.
- Recovery must not execute the same document concurrently or overwrite a newer run.
- Existing chat and meeting tools must keep their current contracts.
- Migration must not lose existing document or vector data.

## Phase 1: Async request context

**Files:** add `enterprise-knowledge-ai-service/src/main/java/com/zjl/knowledge/config/ContextPropagatingTaskDecorator.java` and corresponding test under `src/test/java/com/zjl/knowledge/config/`.

- [x] Test capture of user context (including project ID) and trace ID at submission, and restoration of the worker's previous context even after an exception.
- [x] Run the focused Maven test and confirm it fails because the decorator does not exist.
- [x] Implement a Spring `TaskDecorator` bean which captures both contexts and restores the worker's prior state in `finally`.
- [x] Run the focused test and knowledge service test suite. Fixed test isolation for `SnowflakeIdUtil`; suite passed.
- [x] Install context propagation on the existing Agent executor and test actual worker execution.

## Subsequent phases

- [x] Add validated structured ZIP import, project permission preservation, compensating storage cleanup, source-preserving parent-child chunking and searchable-text reconstruction.
- [x] Add authorized parent-context expansion with document, parent, enabled and sensitivity checks.
- [ ] Verify structured import and retrieval end to end against MySQL, object storage and Milvus.
- [x] Add reliable-task schema and token-fenced create, claim, heartbeat, success, failure and timeout recovery primitives.
- [x] Persist document deletion compensation in the deletion transaction; execute and retry object and vector deletes under a fenced database row lock.
- [x] Integrate persistent claiming and fencing into document chunk execution; keep old chunks until staged chunks and vector synchronization are ready to publish.
- [x] Verify competing task claims and interrupted vector synchronization against real MySQL and Milvus.
- [x] Verify read-only shadow comparison against isolated MySQL and real Milvus collections in vector-only and hybrid modes, including document permission filtering.
- [ ] Bound all external work while holding task and document locks; verify hung-worker recovery and MySQL snapshot behavior under concurrent publication.
- [ ] Integrate consistency checks and failure handling.
- [x] Add assistant-message feedback API, ownership checks, persisted message IDs, SSE message ID and incremental schema migration.
- [ ] Integrate citation, evidence and Agent tracing; verify authorization across every endpoint. RAG source IDs, authorized preview and fabricated-citation rejection are connected; remaining evidence and trace coverage still needs migration.
- [ ] Integrate evaluation datasets, evaluation runs, generation routes and shadow comparisons; remove all complaint coupling. Immutable datasets, synchronous retrieval metrics, sample-level outcomes, manual candidate review, isolated candidate snapshot construction, persisted build status and read-only comparison are connected; incremental synchronization and production route switching remain.
- [ ] Review APIs, schema migration and configuration; run full module tests and available integration tests.
