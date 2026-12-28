# dbunit-maven-plugin

* **Release tags.** `plugin-<x.y.z>`.
* **Layout.** One Maven module: `src/main/java`, `src/test/java`, and the site pages in `src/site`. `src/example` holds the example project that the integration tests run.
* **Rules check.** The `skipRules` setting leaves out `final-class`: the `CLAUDE.md` does not have this rule. It allows each database name as a scope without listing the names, so ignore a `subject-scope` hit on one.
* **Credit check.** It applies: `due-to` is a GitHub login.
* **Snapshot for probes.** `snapshot.sh . <sha> <dir>`, with no Maven arguments.
* **Compiling one commit.** The default, a compile with the Maven wrapper.
* **Tip checks.** `verify_copy.sh . <work dir> <name>` runs that of the `tipChecks` setting, `clean verify`: the unit tests, and the integration tests with `maven-invoker-plugin`.
* **Database checks.** None beyond the tip checks, which use an in-memory HSQLDB.
* **Sweeps.** The written rules, probes, the public API diff (the Mojo parameters are public API too, and `javap` does not show those), stale names, and the flat diff lists.
* **Checks while working.** `./mvnw clean test` is the whole unit suite, and `./mvnw -o test -Dtest=<Class>` one class. `./mvnw clean verify` adds the integration tests.
* **Site.** Build it in a throwaway copy with `./mvnw clean package site -DskipTests`, and read the changed pages under `target/site`.
* **CI.** `build-any-branch.yml` has one job, `build-and-test`: `clean verify` on Java 21, and then the example project again on Java 8. It can start by hand. A pull request has a run of its own, also for a branch of the repository, and only that run builds the merge with the base branch. A push that changes only the site, `*.adoc` files, or `*.md` files starts no build. Reproduce with `./mvnw clean verify`, and the Java 8 step with `./mvnw verify -DskipTests "-Dinvoker.javaHome=<JDK 8>"`. After a failure, `gh run download <id> -R dbunit/dbunit-maven-plugin -n test-reports` gives the test reports and the log of the example project. Only the first part of `known-causes.md` applies. `publish-docs.yml` publishes the site.
* **Releases.** Every release so far shipped from `main`, and there is no release branch. `issue_status.py` expects the next minor release for work on `main`: when the maintainer plans a patch release from `main`, that patch is the right milestone, and the difference is no mistake.
* **Issues.** Label groups `area:`, `db:`, `format:`, `goal:`, and `type:`. The project board is project 3, "dbunit-maven-plugin Kanban". The `CLAUDE.md` wants an issue's milestone, Status, and assignee set, without asking, when its commit lands. Some issues came from SourceForge.
