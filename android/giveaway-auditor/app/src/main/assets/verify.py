#!/usr/bin/env python3
"""Independent verifier for a Giveaway Auditor bundle (draw algorithm: drand dchoose 1.0.x).

Run it from the unzipped bundle folder:

    python3 verify.py              # checks everything, downloads the drand round and chain info
    python3 verify.py --offline    # no downloads (the randomness then can't be checked against drand)

Needs only the Python 3.8+ standard library.
Exit code: 0 = every check passed, 1 = a check failed, 2 = no failures but something couldn't be checked.
"""
import hashlib
import json
import os
import re
import sys
import urllib.request
from datetime import datetime, timezone

GENESIS = "0" * 64
HERE = os.path.dirname(os.path.abspath(__file__))
RELAYS = ["https://api.drand.sh", "https://api2.drand.sh", "https://api3.drand.sh", "https://drand.cloudflare.com"]
CRITERIA = [("LIKE", "requireLike"), ("RETWEET", "requireRetweet"), ("FOLLOW", "requireFollow"), ("COMMENT", "requireComment")]

failures, warnings = [], []


def check(ok, what):
    print(("  PASS  " if ok else "  FAIL  ") + what)
    if not ok:
        failures.append(what)
    return ok


def warn(what):
    print("  WARN  " + what)
    warnings.append(what)


def note(what):
    print("  NOTE  " + what)


def sha256(b):
    return hashlib.sha256(b).digest()


def sha256_hex(b):
    return hashlib.sha256(b).hexdigest()


def iso(ms):
    return datetime.fromtimestamp(ms / 1000, tz=timezone.utc).strftime("%Y-%m-%d %H:%M:%S UTC")


INSTANT = re.compile(r"^(\d{4})-(\d\d)-(\d\d)T(\d\d):(\d\d):(\d\d)(\.\d{1,9})?Z$")


def parse_instant(s):
    """Same strings java.time.Instant.parse accepts in practice: 2026-12-12T23:59:59(.fff)Z. Returns ns since epoch."""
    m = INSTANT.match((s or "").strip())
    if not m:
        return None
    y, mo, d, h, mi, se = (int(x) for x in m.groups()[:6])
    frac = (m.group(7) or ".")[1:].ljust(9, "0")
    try:
        secs = int(datetime(y, mo, d, h, mi, se, tzinfo=timezone.utc).timestamp())
    except ValueError:
        return None
    return secs * 1_000_000_000 + int(frac)


def parse_entries(text):
    out = []
    for line in text.strip().split("\n"):
        if line:
            name, _, uid = line.rpartition(",")
            out.append((name, uid or None))
    return out


def draw(entries, randomness_hex, picks, winners):
    """Same steps as drand's dchoose 1.0.x select(); see README.txt."""
    lines = sorted(n + "," + (u or "") for n, u in entries)  # = JavaScript's default sort for ASCII
    if picks >= len(lines):
        chosen = [(0, len(lines) - i, l) for i, l in enumerate(lines)]
    else:
        list_hash = sha256_hex("\n".join(lines).encode("utf-8"))
        state = sha256(list_hash.encode("ascii") + bytes.fromhex(randomness_hex))
        pool, chosen = list(lines), []
        for _ in range(picks):
            state = sha256(state)
            n = len(pool)
            idx = int.from_bytes(state, "little") % n
            chosen.append((idx, n, pool.pop(idx)))
    out = []
    for k, (idx, n, l) in enumerate(chosen):
        name, _, uid = l.rpartition(",")
        out.append({"rank": k + 1, "isAlternate": k >= winners, "index": idx, "poolSize": n, "username": name, "userId": uid or None})
    return out


def read_csv(path):
    with open(path, encoding="utf-8") as f:
        rows = f.read().split("\n")
    head = rows[0].split(",")
    return [dict(zip(head, r.split(","))) for r in rows[1:] if r]


def reply_counts(row, settings, post_id, cutoff_ns):
    """Mirror of Eligibility.replyCounts in the app."""
    target = row.get("in_reply_to_id") or None
    if settings["commentScope"] == "DIRECT_REPLY" and post_id and target and target != post_id:
        return False
    when = row.get("evidence_time") or None
    if cutoff_ns is not None and when is not None:
        t = parse_instant(when)
        if t is None or t > cutoff_ns:
            return False
    return True


def rebuild_eligibility(audit, lock, sources):
    """Mirror of Eligibility.compute in the app. Returns (eligible keys, host-supplied count, missing sources)."""
    s = lock["settings"]
    required = [c for c, flag in CRITERIA if s.get(flag, True)]
    marks = audit.get("manualMarks", [])
    missing = [c for c in required if c not in sources and not any(m["criterion"] == c for m in marks)]
    post = audit.get("post") or {}
    post_id = lock["postId"]
    cutoff = parse_instant(s.get("replyCutoffUtc", "")) if s.get("replyCutoffUtc", "").strip() else None
    by_key, name_to_key = {}, {}
    for with_id in (True, False):
        for c in required:
            for r in sources.get(c, []):
                uid = r.get("user_id") or None
                if (uid is not None) != with_id:
                    continue
                if c == "COMMENT" and not reply_counts(r, s, post_id, cutoff):
                    continue
                name = r["username"].lower()
                if uid is not None:
                    k = "id:" + uid
                    name_to_key.setdefault(name, k)
                    acc = by_key.setdefault(k, {"username": r["username"], "userId": uid, "met": set(), "api": set()})
                else:
                    k = name_to_key.setdefault(name, "u:" + name)
                    acc = by_key.setdefault(k, {"username": r["username"], "userId": None, "met": set(), "api": set()})
                acc["met"].add(c)
                if r.get("origin", "api") != "import":
                    acc["api"].add(c)
    for m in marks:
        if m["criterion"] in required:
            k = name_to_key.get(m["username"].lower())
            if k in by_key:
                by_key[k]["met"].add(m["criterion"])
    excluded = {e["username"].lower() for e in audit.get("exclusions", [])}
    host_id, host_name = post.get("authorId"), (post.get("authorUsername") or "").lower() or None
    eligible, host_supplied = set(), 0
    for k, a in by_key.items():
        is_host = s.get("excludeHost", True) and ((host_id is not None and a["userId"] == host_id) or a["username"].lower() == host_name)
        if is_host or a["username"].lower() in excluded or any(c not in a["met"] for c in required):
            continue
        eligible.add(k)
        if a["met"] - a["api"]:
            host_supplied += 1
    return (set() if missing else eligible), host_supplied, missing


def event_hash(e):
    body = "%s\n%d\n%d\n%s\n" % (e["prevHash"], e["seq"], e["atMs"], e["type"])
    for k in sorted(e["details"]):
        body += "%s=%s\n" % (k, e["details"][k].replace("\\", "\\\\").replace("\n", "\\n"))
    return sha256_hex(body.encode("utf-8"))


def fetch_json(path):
    for relay in RELAYS:
        try:
            req = urllib.request.Request(relay + path, headers={"User-Agent": "giveaway-verify"})
            with urllib.request.urlopen(req, timeout=20) as f:
                return relay, json.load(f)
        except Exception as ex:  # try the next relay
            print("        (%s: %s)" % (relay, ex))
    return None, None


def main():
    offline = "--offline" in sys.argv
    with open(os.path.join(HERE, "audit.json"), encoding="utf-8") as f:
        audit = json.load(f)
    lock, result, log = audit.get("lock"), audit.get("draw"), audit.get("log", [])
    print("Giveaway audit check")
    if not lock:
        print("This bundle has no locked entry list; nothing to verify.")
        return 1
    post = audit.get("post") or {}
    print("Post: https://x.com/%s/status/%s" % (post.get("authorUsername", "?"), lock["postId"]))

    print("\n1. Entry list")
    with open(os.path.join(HERE, "eligible_entries.txt"), "rb") as f:
        raw = f.read()
    entries = parse_entries(raw.decode("utf-8"))
    check(sha256_hex(raw) == lock["listSha256"], "SHA-256 of eligible_entries.txt = %s" % lock["listSha256"])
    check([(e["username"], e.get("userId")) for e in lock["entries"]] == entries, "file matches the locked list in audit.json (%d entries)" % len(entries))
    lines = raw.decode("utf-8").split("\n")
    keys = [n.lower() for n, _ in entries]
    check(lines == sorted(lines) and len(set(keys)) == len(keys), "lines sorted (dchoose order), no duplicate accounts")

    print("\n2. Who was eligible (rebuilt from the source lists with the locked rules)")
    sources = {}
    for s in audit.get("sources", []):
        path = os.path.join(HERE, s["file"])
        if not os.path.exists(path):
            check(False, "%s is missing from the bundle" % s["file"])
            continue
        with open(path, "rb") as f:
            check(sha256_hex(f.read()) == s["sha256"], "%s matches its recorded SHA-256 (%d rows; %s%s)"
                  % (s["file"], s["count"], s["method"], "" if s["complete"] else "; INCOMPLETE: " + s["note"]))
        sources[s["criterion"]] = read_csv(path)
    if audit.get("manualMarks"):
        path = os.path.join(HERE, "sources", "manual_marks.csv")
        ok = os.path.exists(path)
        if ok:
            with open(path, "rb") as f:
                ok = sha256_hex(f.read()) == audit.get("manualMarksSha256")
        check(ok, "sources/manual_marks.csv present and matches its SHA-256 (%d hand confirmations)" % len(audit["manualMarks"]))
    eligible, host_supplied, missing = rebuild_eligibility(audit, lock, sources)
    if missing:
        check(False, "no data at all for required rule(s): %s" % ", ".join(missing))
    locked_keys = {("id:" + e["userId"]) if e.get("userId") else ("u:" + e["username"].lower()) for e in lock["entries"]}
    extra, absent = locked_keys - eligible, eligible - locked_keys
    check(not extra and not absent, "rebuilt eligible list equals the locked list (%d)%s" % (
        len(eligible), "" if not (extra or absent) else ": %d locked but not eligible, %d eligible but not locked" % (len(extra), len(absent))))
    note("rules: " + lock["rules"])
    if host_supplied:
        warn("%d of %d eligible entrants qualify partly on host-supplied data (imported lists or hand confirmations), not X data"
             % (host_supplied, len(eligible)))

    print("\n3. Commitment and timing")
    ct = lock.get("commitmentText", "")
    check(lock["listSha256"] in ct and ("round %d" % lock["round"]) in ct and ("dchoose -c %d " % lock["picks"]) in ct
          and ("Log: " + lock["logHeadAtLock"][:16]) in ct and ("%d winner" % lock["winners"]) in ct,
          "commitment text states the list SHA-256, round, number of picks/winners and log head")
    locks = [e for e in log if e["type"] == "LIST_LOCKED"]
    last = locks[-1] if locks else None
    check(last is not None and last["prevHash"] == lock["logHeadAtLock"] and last["details"].get("list_sha256") == lock["listSha256"]
          and last["details"].get("drand_round") == str(lock["round"]) and last["details"].get("picks") == str(lock["picks"]),
          "LIST_LOCKED log event matches the lock and follows log head %s" % lock["logHeadAtLock"][:16])
    expected_time = lock["drandGenesis"] + (lock["round"] - 1) * lock["drandPeriod"]
    check(expected_time == lock["roundTimeSec"], "round %d is produced at %s" % (lock["round"], iso(lock["roundTimeSec"] * 1000)))
    check(lock["roundTimeSec"] * 1000 > lock["lockedAtMs"], "lock (%s, host's phone clock) is before the round" % iso(lock["lockedAtMs"]))
    c = audit.get("commitment")
    if c:
        pid = int(c["postId"])
        posted = (pid >> 22) + 1288834974657
        print("        commitment post: %s" % c["url"])
        check(posted == c["postedAtMs"], "post id %s encodes the recorded time %s" % (c["postId"], iso(posted)))
        check(posted < lock["roundTimeSec"] * 1000, "commitment post was made BEFORE the round (%s < %s)" % (iso(posted), iso(lock["roundTimeSec"] * 1000)))
        print("        Open the link and confirm the post shows the same SHA-256 and round number.")
    else:
        warn("no commitment post recorded: ask the host for the X post with this SHA-256, and check it predates %s"
             % iso(lock["roundTimeSec"] * 1000))

    if not result:
        print("\nNo draw yet.")
    else:
        print("\n4. Randomness (drand chain %s, round %d)" % (lock["drandChainHash"], lock["round"]))
        check(result["round"] == lock["round"], "draw used the pre-announced round")
        check(sha256_hex(bytes.fromhex(result["signature"])) == result["randomness"].lower(), "randomness = SHA-256(signature)")
        if offline:
            warn("drand not contacted (--offline): the randomness is not confirmed as drand's")
        else:
            relay, info = fetch_json("/%s/info" % lock["drandChainHash"])
            if check(info is not None, "downloaded chain info from %s" % relay):
                check(info.get("genesis_time") == lock["drandGenesis"] and info.get("period") == lock["drandPeriod"]
                      and info.get("public_key", "").lower() == lock["drandPublicKey"].lower() and info.get("hash") == lock["drandChainHash"],
                      "chain genesis, period and public key match the lock")
            relay, beacon = fetch_json("/%s/public/%d" % (lock["drandChainHash"], lock["round"]))
            if check(beacon is not None, "downloaded round %d from %s" % (lock["round"], relay)):
                check(beacon["randomness"].lower() == result["randomness"].lower(), "public randomness matches the bundle")
                check(beacon["signature"].lower() == result["signature"].lower(), "public signature matches the bundle")

        print("\n5. Winners")
        picks = draw(entries, result["randomness"], lock["picks"], lock["winners"])
        for p, q in zip(picks, result["picks"]):
            same = all(p[k] == q.get(k) for k in ("rank", "index", "poolSize", "username", "userId", "isAlternate"))
            check(same, "%s #%d: @%s (entry %d of %d)" % ("Alternate" if p["isAlternate"] else "Winner", p["rank"], p["username"], p["index"], p["poolSize"]))
        check(len(picks) == len(result["picks"]), "same number of picks (%d)" % len(picks))
        draws = [e for e in log if e["type"] == "DRAW"]
        check(len(draws) == 1 and draws[0]["details"].get("randomness") == result["randomness"]
              and draws[0]["details"].get("picks") == " ".join("%d:%s" % (p["rank"], p["username"]) for p in picks),
              "exactly one DRAW in the log, matching these picks")
        print("        Cross-check with drand's own tool:  npx dchoose -f eligible_entries.txt -c %d -r %s" % (lock["picks"], result["randomness"]))

    print("\n6. Audit log and earlier attempts")
    prev, ok = GENESIS, True
    for i, e in enumerate(log):
        if e["seq"] != i + 1 or e["prevHash"] != prev or e["hash"] != event_hash(e):
            ok = False
            print("        broken at event %d (%s)" % (i + 1, e["type"]))
            break
        prev = e["hash"]
    check(ok, "%d events, each linked to the one before" % len(log))
    for e in log:
        d = e["details"]
        if e["type"] == "LOCK_DISCARDED":
            late = e["atMs"] >= int(d.get("round_time_sec", "0") or 0) * 1000
            check(not late, "a lock (list %s…, round %s) was discarded at %s%s" % (
                d.get("list_sha256", "")[:16], d.get("drand_round"), iso(e["atMs"]),
                " AFTER its round was public (a possible re-roll)" if late else ", before its round; reason: " + d.get("reason", "")))
        if e["type"] == "NEW_GIVEAWAY" and d.get("previous_post_id") == lock["postId"]:
            if d.get("previous_drawn") == "true" or d.get("previous_round_public") == "true":
                check(False, "an earlier giveaway for THIS post was drawn or reached its round, then restarted (winners then: %s)"
                      % (d.get("previous_winners") or "not drawn"))
            elif d.get("previous_list_sha256"):
                warn("an earlier giveaway for this post was locked (list %s…) and restarted before its round" % d["previous_list_sha256"][:16])
    for h in audit.get("deviceHistory", []):
        if h.get("postId") == lock["postId"] and (h.get("drawn") or h.get("roundPublicAtEnd")) and \
                not any(e["type"] == "NEW_GIVEAWAY" and e["details"].get("previous_log_head") == h["logHead"] for e in log):
            check(False, "this device has an earlier drawn giveaway for the same post (log head %s…)" % h["logHead"][:16])
    if len(locks) > 1:
        note("the list was locked %d times. Every lock's SHA-256 and round:" % len(locks))
        for e in locks:
            print("        %s  round %s" % (e["details"].get("list_sha256"), e["details"].get("drand_round")))
    print("        Check the host's X timeline has no other commitment posts for this giveaway.")

    if failures:
        print("\nRESULT: %d CHECK(S) FAILED" % len(failures))
        return 1
    if warnings:
        print("\nRESULT: PASSED, WITH %d WARNING(S) TO REVIEW" % len(warnings))
        return 2
    print("\nRESULT: ALL CHECKS PASSED")
    return 0


if __name__ == "__main__":
    sys.exit(main())
