# HEAD DIRECTIVE: Hermes must run one session = 9 parallel subagents

Issued 26 Oct 2026 22:30 IST by the head (Claude Code) after auditing the three Hermes state.db files.

## Finding
Across ~2,500 to ~4,000 messages per profile, each Hermes session made only 7-8 `delegate_task` calls in total, mostly 1-5 tasks wide (one 8). The user's mandate is 3 sessions x 9 parallel subagents. The lanes are working mostly as single agents.

## Rule from the next Hermes launch onward
1. Every Hermes lane prompt must instruct the lane to: split its work package into 9 independent, non-overlapping sub-tasks (different files or test areas), then call `delegate_task` ONCE with `tasks` = 9 entries (max_concurrent_children is 9). Wait for all 9, review each result, integrate, then run the next wave of 9. Repeat until the package is done.
2. Each sub-task prompt must be self-contained: repo path, worktree path, files it owns, files it must not touch, the full acceptance check, and "read docs/android/MISSION.md, ARCHITECTURE.md and BEHAVIOR_SPEC.md first; verify your own work before reporting".
3. Subagents share one worktree per lane: assign disjoint file sets so they never edit the same file. The lane lead (the Hermes session itself) is the only one that commits, after running the lane's gradle test task.
4. If fewer than 9 independent pieces exist, pad with review/test/fixture/accessibility/verification sub-tasks (e.g. adversarial test writers, fixture authors, code reviewers for the other 8 pieces). Never launch a wave narrower than 7 unless the package truly cannot be split; log why in ORCHESTRATOR-LOG.md.
5. Do NOT kill a lane mid-commit. Let the current lane finish or reach a commit boundary, then relaunch it with the swarm prompt. Orchestrator (Codex) decides the boundary.
6. Orchestrator verification: after each lane, check `state.db` for `delegate_task` calls and their `tasks` length; record "wave sizes" in ORCHESTRATOR-LOG.md. Target: 3 lanes x 9 = 27 concurrent subagents at peak, bounded by RAM (alarm 8 GB free; at most one emulator, owned by the orchestrator).
7. Gradle is the shared bottleneck: subagents must not run gradle concurrently. Only the lane lead runs gradle (`--no-daemon`, org.gradle.jvmargs 2g). Subagents write code/tests/docs and may run pure Kotlin/JVM unit tests only via the lane lead.

## Phone hold still applies
No work that needs the real USB phone before ~22:45 IST (see HEAD_DIRECTIVE_PHONE_HOLD.md).

---
## UPDATE 27 Oct 2026 00:50 IST - owner: 3 sessions x 18 parallel subagents (time is short)
The owner raised the width: every Hermes session now runs 18 parallel subagents per wave (3 lanes x 18 = 54 concurrent). `max_concurrent_children` is set to 18 in the default config and in profiles agent1/agent2/agent3 (backups `config.yaml.bak-pre18-*`); it takes effect on each lane's NEXT launch, so relaunch every lane at its next safe commit boundary. Rules change as follows: one `delegate_task` call with `tasks` of length 18 per wave (never narrower than 14 without a logged reason); pad with adversarial test writers, fixture authors, reviewers of the other subagents' diffs, and accessibility/localisation checkers; disjoint file ownership is mandatory (18 writers on one worktree is a merge hazard: give each subagent an exclusive file list, and the lane lead alone runs Gradle and commits). Watch 9Router rate limits and free RAM (alarm below 8 GB): if 9Router returns 429/503, drop that lane to 12 for the wave and log it. Verification: Codex checks `delegate_task` tasks length in each profile state.db and logs wave sizes.

---
## UPDATE 27 Oct 2026 20:50 IST (head): nine subagents ALL THE TIME means the lead must not work alone
Measured from the three profile state.db files: after its first 9-task wave, each lane lead (agent1, agent2, agent3) spent 45+ minutes editing, building and testing alone (last subagent session started 19:43 to 19:54, now 20:41). The owner wants 9 subagents running in parallel at all times, per session. Rules for every NEXT package prompt and for any relaunch:
1. The lane lead must NOT edit source files, write tests, or run searches itself, except for Gradle runs, git commits/pushes and merging child output. All implementation, test writing, fixture writing, review, documentation and verification work is delegated, in waves of exactly 9 children (one delegate_task call with 9 tasks), one wave right after another with no gap.
2. While Gradle or the emulator is busy for the lead, the NEXT wave must already be running: split work so there are always 9 independent tasks available (implementation in exclusive files, adversarial test writers, fixture authors, reviewers of the previous wave's diffs, UI-path test authors, localisation checkers, accessibility checkers, doc writers).
3. The lead records every wave start and end time and size in docs/android/ORCHESTRATOR-LOG.md; the orchestrator checks the state.db for a subagent session started in the last 10 minutes for each profile and, if a lane has had none for 15 minutes while its package is not finished, tells the lane (by relaunching ONLY at a package boundary, never mid-package) to follow rule 1.
4. Do not restart a lane that is mid-package just to change this behaviour: finish the package, merge it, then launch the next package with these rules.

---
## UPDATE 27 Oct 2026 22:05 IST (owner order): THREE sessions x EIGHTEEN subagents, always
The owner ordered, again, 3 Hermes sessions in parallel and 18 subagents per session in parallel at all times (54 concurrent). max_concurrent_children and oneshot_max_children are 18 in the default config and in agent1/agent2/agent3 (backups config.yaml.bak-pre18b-*), taking effect at each lane's next launch. This SUPERSEDES the width 9 of the 19:40 orchestrator prompt. Rules: one delegate_task call with exactly 18 tasks per wave (12 only after a logged 429/503 from 9Router), waves back to back, the lead delegates all implementation and only runs Gradle, commits, pushes and merges child output, checkpoint push at least every 20 minutes. Lanes currently mid-package are NOT restarted: at their package boundary (PR opened or work pushed) the orchestrator launches the next package immediately at width 18 with these rules.
