# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html). `develop` carries `-SNAPSHOT` versions; releases are
tagged `vX.Y.Z` on `main`.

## [Unreleased]

## [0.1.0] - 2026-12-22

### Added
- Parent console and student app (one web app, Ukrainian UI) on a layered Java backend with an API-first contract.
- Parent login with TOTP, student sign-in through the connector, sessions.
- Curriculum editing and textbook PDF parsing into reviewed lessons.
- Student onboarding wizard (first cut).
- Practice task generation from reviewed lessons by the teacher agent, with subject boards for the student.
- Attempts: starting a task, autosaved answers, submission.
- Grading: deterministic checks, AI evaluation of open answers with a confidence recheck, grades on the 12-point scale.
- Knowledge map: evidence from grades, mastery levels per competency with reasons, fading-skill detection.
- Prerequisite gating: tasks wait for the skills they build on; the parent can allow a task anyway.
- Planner: a 7-day schedule of the student's tasks within their free time, with 45-minute sessions, breaks and a daily
  cap, automatic rescheduling of missed work, remedial and review tasks requested for gaps and fading skills, and
  program coverage per subject; the parent's «План» page with «Перепланувати» and the student's «Мій розклад».

[Unreleased]: https://github.com/petrzhylenko/UATeacher/compare/v0.1.0...develop
[0.1.0]: https://github.com/petrzhylenko/UATeacher/releases/tag/v0.1.0
