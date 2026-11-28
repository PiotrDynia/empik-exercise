# Working with AI: running log

A log written as we go, recording what the AI assistant (Claude Code) was used for, where it helped, and where its output had to be corrected. It feeds the "Working with AI" section of the README.

Format for each entry: **task**, **what worked**, **what needed correction**, **lesson**.

---

## 2026-11-28: Planning

- **Task:** turn the Polish brief into a plan (`docs/PLAN.md`).
- **What worked:**
  - The assistant asked structured multiple-choice questions on the key decisions, each with trade-offs and a recommendation. The questions covered: Java vs Kotlin, EAV vs JSONB, what happens on category change, bulk change and the ACTIVE rule, concurrency, frontend stack, data access, seeding, build tool.
  - I chose the options. The assistant wrote a plan covering schema, API, frontend, generator, phases, tests and verification.
- **What needed correction:**
  - I changed some recommendations: Java instead of the suggested Kotlin, Maven instead of Gradle.
  - Otherwise nothing; the plan is still reviewed step by step as we implement.
- **Lesson:** use the AI to bring up the decision points and their trade-offs quickly, but make the decisions myself. Work in small steps with a review after each.

## 2026-11-28: Phase 0, backend skeleton

- **Task:** a Spring Boot project with a health endpoint.
- **What worked:**
  - The assistant checked the environment before starting. It found no Maven and no Docker, so it used the Maven wrapper and generated the project with start.spring.io instead of writing the pom from memory.
  - It also caught that Spring Boot 3.x is no longer offered, and that 4.2.0 had only just been released, so it picked 4.1.3 and updated the plan.
- **What needed correction:**
  1. **Wrong version string.** The Initializr metadata gives the version as `4.1.3.RELEASE`, and the assistant put that into the pom as-is. Maven Central publishes it as `4.1.3`, so the first build failed with "Non-resolvable parent POM". The fix was to check Maven Central's `maven-metadata.xml`.
  2. **Outdated API knowledge.** The first health test injected `RestClient.Builder`, which is how it works in Boot 3. In Boot 4 that bean's auto-configuration has moved to a separate module, so the test failed with `NoSuchBeanDefinitionException`. The fix was to use `RestClient.create(...)`. The same build also showed that Boot 4 renamed the web starter to `spring-boot-starter-webmvc`.
- **Lesson:** the model's knowledge leans toward older, more widely documented versions (Boot 3 APIs). Check each fact against the real build or the real repository instead of trusting the generated code, and run the tests after every step.
