# Test quarantine

A named Android test that has proven flaky may be listed in
`scripts/test-quarantine.json` so its failure is advisory in the production
gate instead of blocking main. It is a pressure valve with hard bounds, all
enforced by `scripts/production_gate.py` on every run — this page is the
process around it, the gate is the enforcement.

## The bounds

- At most 5 entries. Widening the cap needs a new written proposal and a new
  team vote; it is never just a longer list.
- Every entry names the exact test (`Class > method`), an owner, the date it
  entered, an expiry at most 30 days after entry, and `green_sha`: a commit
  whose required workflows all finished green on their first attempt.
- Entry only after a green run on the same tree. The commit that adds or
  renews an entry must carry the same content as its `green_sha`, apart from
  the quarantine file itself. A test that has only ever failed cannot enter;
  its first failure blocks, exactly as before.
- A quarantined failure is visible in every gate run: entries are printed
  every time, and a failure prints a warning naming the test, its owner and
  its expiry. The verdict counts it as advisory, never as green.
- Expiry is fail closed. An expired entry blocks the gate even if its test
  passes, until it is renewed or removed. Renewal is a new commit, needs a
  fresh same-tree green, and needs two team votes on the exact head, like any
  other merge.
- Only an Android unit-test failure can be advisory, and only when every
  failing job in the Android and acceptance workflows failed on listed tests
  and nothing else. An unlisted failure, an unreadable log, a cancelled run,
  or any other red check blocks as before.
- Nothing is re-run until green and no assertion is weakened to earn an
  entry. The quarantined test still runs in every suite.

## Adding an entry

1. The test failed on a commit and blocked it. That failure stands; do not
   re-run the job.
2. The same content later passes in a full green run (for example a
   docs-only commit on the same tree). That commit is the `green_sha`.
3. Open a branch whose only change is the quarantine file, with the entry
   filled in and an expiry the owner commits to fixing within.
4. Two votes on the exact head, full green checks, then merge. The gate
   re-verifies the cap, owner, dates and same-tree green on the merge commit
   itself, so an entry that does not meet the bounds cannot land quietly.

## Removing an entry

Fix the flake (usually through `WaitHarness.kt`, the one waiting harness),
then remove the entry in its own commit with the usual votes. An entry whose
test passes again is removed, not renewed by habit.
