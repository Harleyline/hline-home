#!/usr/bin/env python3
"""Overwrite one asset on a GitHub Release.

Rule from the owner: ALWAYS read the current Release first, then DELETE the old
asset of the same name, then POST the new one. The download URL never changes.

Usage:
    python3 tools/upload-release.py \
        --tag v1.63-diag \
        --apk /path/to/HLine-TV-1.63-diag.apk \
        [--name HLine-TV-1.63-diag.apk]

The token comes from GITHUB_TOKEN, or from local/github.token (gitignored).
It is never printed by this script.
"""

import argparse
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request

REPO = "Harleyline/hline-home"


def call(url, token, method="GET", body=None, ctype=None):
    req = urllib.request.Request(url, data=body, method=method)
    req.add_header("Authorization", "Bearer " + token)
    req.add_header("Accept", "application/vnd.github+json")
    req.add_header("X-GitHub-Api-Version", "2022-11-28")
    req.add_header("User-Agent", "hline-release-upload/1.0")
    if ctype:
        req.add_header("Content-Type", ctype)
    try:
        with urllib.request.urlopen(req, timeout=180) as resp:
            return resp.status, resp.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()
    except Exception as e:
        return 0, str(e).encode()


def fail(step, code, body):
    print("FAILED at %s: HTTP %s  %s" % (step, code, body[:300].decode(errors="ignore")))
    sys.exit(1)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tag", required=True, help="release tag, e.g. v1.63-diag")
    ap.add_argument("--apk", required=True, help="local apk path")
    ap.add_argument("--name", default=None, help="asset name; defaults to the apk file name")
    args = ap.parse_args()

    token = os.environ.get("GITHUB_TOKEN", "").strip()
    if not token:
        # Keep the token out of the repo. local/ is in .gitignore, same as the
        # weather and astronomy keys, so a future upload needs no hunting (11-10).
        local = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "local", "github.token")
        if os.path.isfile(local):
            token = open(local, encoding="utf-8").read().strip()
    if not token:
        print("No token: set GITHUB_TOKEN or write local/github.token")
        sys.exit(1)
    if not os.path.isfile(args.apk):
        print("APK not found:", args.apk)
        sys.exit(1)
    name = args.name or os.path.basename(args.apk)

    code, body = call("https://api.github.com/user", token)
    if code != 200:
        fail("verify token", code, body)
    print("token OK ->", json.loads(body).get("login"))
    # GitHub reports the expiry in this header. Surface it on every upload so a
    # 30-day token never again dies silently between releases (11-10).
    try:
        r = urllib.request.Request("https://api.github.com/user")
        r.add_header("Authorization", "Bearer " + token)
        r.add_header("User-Agent", "hline-release-upload/1.0")
        with urllib.request.urlopen(r, timeout=20) as resp:
            exp = resp.headers.get("github-authentication-token-expiration")
        if exp:
            from datetime import datetime, timezone
            dt = datetime.strptime(exp, "%Y-%m-%d %H:%M:%S UTC").replace(tzinfo=timezone.utc)
            days = (dt - datetime.now(timezone.utc)).days
            print("token 到期: %s（剩余 %d 天）" % (exp, days))
            if days <= 14:
                print("  注意：快到期了。到 https://github.com/settings/tokens 重新生成一份，")
                print("        覆盖 local/github.token 即可，脚本下次会自动读新的。")
    except Exception:
        pass

    # 1. Read the live Release before touching anything.
    rel_url = "https://api.github.com/repos/%s/releases/tags/%s" % (REPO, args.tag)
    code, body = call(rel_url, token)
    if code != 200:
        fail("read release", code, body)
    rel = json.loads(body)
    rid = rel["id"]
    print("release: tag=%s id=%s" % (rel["tag_name"], rid))
    for a in rel["assets"]:
        print("  existing: %s size=%s updated=%s" % (a["name"], a["size"], a["updated_at"]))

    # 2. Delete the old asset with the same name.
    for a in rel["assets"]:
        if a["name"] == name:
            code, body = call(
                "https://api.github.com/repos/%s/releases/assets/%s" % (REPO, a["id"]),
                token, method="DELETE",
            )
            if code not in (200, 204):
                fail("delete old asset", code, body)
            print("  deleted old asset")

    # 3. Upload the new one.
    data = open(args.apk, "rb").read()
    upload = "https://uploads.github.com/repos/%s/releases/%s/assets?name=%s" % (
        REPO, rid, urllib.parse.quote(name),
    )
    code, body = call(upload, token, method="POST", body=data,
                      ctype="application/vnd.android.package-archive")
    if code not in (200, 201):
        fail("upload", code, body)
    print("  uploaded %d bytes" % len(data))

    # 4. Verify what is actually live now.
    code, body = call(rel_url, token)
    if code != 200:
        fail("verify release", code, body)
    rel2 = json.loads(body)
    for a in rel2["assets"]:
        print("  live: %s size=%s updated=%s downloads=%s" % (
            a["name"], a["size"], a["updated_at"], a["download_count"]))
    print("DONE  https://github.com/%s/releases/download/%s/%s" % (REPO, args.tag, name))


if __name__ == "__main__":
    main()
