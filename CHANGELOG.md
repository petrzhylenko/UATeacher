# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html). `develop` carries `-SNAPSHOT` versions; releases are
tagged `vX.Y.Z` on `main`.

## [Unreleased]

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
- Diagnostic assessment: a short adaptive check per subject that maps what the student already knows.
- Telegram parent channel: bind a chat with a one-time code; notifications about content to review, unclear grades
  and blocked tasks; a daily evening report.
- Program review now proposes prerequisite links between outcomes («X потрібне, щоб Y», with strength and a reason). The parent approves or rejects them like outcomes, and approved links feed the diagnostic and prerequisite gating.
- Subjects enrolled before their curriculum existed can now be started: the «Програми» page lists them, offers the active curricula and textbooks («можна розпочати»), and starting one opens its diagnostic.
- Trainer hints: in practice tasks the student can ask for up to three graded hints per question (never the answer);
  hints count against independence in the knowledge map and are refused in test mode.
- Remediation and test variants: after every third failure in a row a task waits for remedial practice and reopens by
  itself once the skill is mastered; the parent can ask for a test-mode task («Контрольна») that gets new questions
  after each failure; overdue tasks are marked.

### Fixed
- A proposed textbook lesson now links to at most 3 programme outcomes, the ones it is mainly about, instead of every outcome an exercise touches on.
- «Перепланувати» with nothing new now says «План не змінився» and how many tasks it requested, instead of repeating the previous plan's numbers as if they were new.
- Tasks can no longer be requested for a subject that has not been started yet; the «Завдання» page lists only started subjects and points to «Програми» for the others.
- Feedback on answers and Trainer hints no longer speak to every student in the masculine («ти зробив»): they use gender-neutral wording («у тебе вийшло», «тобі вдалося»).
- A diagnostic follow-up question no longer reuses the words or answer options of the question before it: the model now sees the whole earlier question, and a repeat is rejected and written again.
- Program outcomes on pages after a section heading no longer land in «Без розділу» when the pages are read in several parts: they keep the section in force, marked «розділ із попередніх сторінок» for review.
- Program extraction no longer marks outcomes as duplicates just because they share an expected-result code, so «Схвалити впевнені» approves them; only the same outcome text for the same grade is a duplicate.
- The planner now gives a student new work: when a subject has fewer than two open tasks, it asks for a task on the next textbook lesson that teaches a competency not yet learned, instead of waiting for gaps.
- The «План» link in the parent console showed a raw text key instead of its label.
- On a test with several variants, the attempt review on the task page listed the other variants' questions as unanswered; each attempt now shows only the questions it was given.

