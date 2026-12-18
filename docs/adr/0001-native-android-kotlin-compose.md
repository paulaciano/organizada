# ADR-0001: Native Android app in Kotlin with Jetpack Compose, single module

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

The app runs on Android phones only, must be native, and has a handful of screens. It is built and maintained by one developer with an AI assistant.

## Decision

Kotlin, Jetpack Compose with Material 3, one Gradle module (`:app`) organized in packages `ui`, `domain`, `data`, `sync`. The `domain` package has no Android dependencies. Dependencies are wired by hand in an application container. Minimum SDK 26.

## Alternatives considered

- **Android Views (XML layouts):** the template default, but Compose is the current recommended toolkit and needs less code for lists and forms.
- **Multi-module (separate pure-Kotlin domain module):** enforces the layering at build level, but adds build configuration a small app does not need; the package boundary and tests are enough.
- **Hilt for dependency injection:** useful in larger apps; here a small manual container is simpler and has no annotation processing.
- **Cross-platform (Flutter, Kotlin Multiplatform):** iPhone is out of scope.

## Consequences

Fast JVM tests for the domain. If the app grows, the `domain` package can be extracted to its own module without code changes.
