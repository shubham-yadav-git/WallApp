#!/usr/bin/env python3
"""Moves a WallApp release through Google Play. Run by GitHub Actions.

  check    is this versionCode new to Play? (writes new=true|false)
  start    put it in Production at 20%
  advance  raise a running rollout to everyone once it looks healthy
  probe    test access without changing anything

The repository is public, so logs never contain crash details or user numbers.
"""
import base64
import datetime as dt
import json
import os
import re
import subprocess
import sys

PACKAGE = "com.sky.wallapp"
START_FRACTION = 0.2
MIN_DAYS = 3        # with proof that people use the version
MAX_DAYS = 8        # without it: Play hides usage of small groups, and review can take 7 days
NOTES = "distribution/whatsnew/whatsnew-en-US"
PLAY = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"
REPORTING = f"https://playdeveloperreporting.googleapis.com/v1beta1/apps/{PACKAGE}"
SCOPES = ["https://www.googleapis.com/auth/androidpublisher",
          "https://www.googleapis.com/auth/playdeveloperreporting"]


# ── Decisions (no network, see test_play_release.py) ─────────────────────────

def started(releases, code, name, notes):
    """Production releases with [code] at 20%; None if it is there already or is not newer."""
    known = [int(c) for r in releases for c in r.get("versionCodes", [])]
    if known and code <= max(known):
        return None
    live = [r for r in releases if r.get("status") == "completed"]
    if not live:
        raise SystemExit("No full Production release to fall back on: release this one by hand.")
    return [{
        "name": name, "versionCodes": [str(code)], "status": "inProgress", "userFraction": START_FRACTION,
        "releaseNotes": [{"language": lang, "text": notes} for lang in ("en-GB", "en-US")],
    }] + live


def running(releases):
    return next((r for r in releases if r.get("status") == "inProgress"), None)


def finished(release):
    done = {k: v for k, v in release.items() if k != "userFraction"}
    done["status"] = "completed"
    return [done]


def decide(age_days, used, new_problems):
    """hold (tell the owner), wait or raise."""
    if new_problems:
        return "hold"
    if age_days >= MAX_DAYS or (age_days >= MIN_DAYS and used):
        return "raise"
    return "wait"


def new_problem_count(issues, code):
    """Crashes and freezes first seen in [code]; an unknown first version counts as new."""
    return sum(1 for i in issues if int(i.get("firstAppVersion", {}).get("versionCode", code)) >= code)


# ── Play ─────────────────────────────────────────────────────────────────────

def session():
    from google.auth.transport.requests import AuthorizedSession
    from google.oauth2 import service_account
    info = json.loads(base64.b64decode(os.environ["PLAY_KEY"]))
    return AuthorizedSession(service_account.Credentials.from_service_account_info(info, scopes=SCOPES))


def call(http, method, url, **kwargs):
    response = http.request(method, url, timeout=60, **kwargs)
    if not response.ok:
        try:
            message = response.json()["error"]["message"]
        except (ValueError, KeyError, TypeError):
            message = response.reason
        raise SystemExit(f"Google Play refused {method} {url.split('?')[0].rsplit('/', 1)[-1]}: "
                         f"{response.status_code} {message}")
    return response.json() if response.content else {}


class Edit:
    """A Play edit: nothing changes unless commit() is called."""

    def __init__(self, http):
        self.http = http
        self.url = f"{PLAY}/edits/{call(http, 'POST', f'{PLAY}/edits', json={})['id']}"

    def codes(self):
        return [b["versionCode"] for b in call(self.http, "GET", f"{self.url}/bundles").get("bundles", [])]

    def production(self):
        return call(self.http, "GET", f"{self.url}/tracks/production").get("releases", [])

    def set_production(self, releases):
        call(self.http, "PUT", f"{self.url}/tracks/production", json={"track": "production", "releases": releases})

    def validate(self):
        call(self.http, "POST", f"{self.url}:validate")

    def commit(self):
        call(self.http, "POST", f"{self.url}:commit")

    def discard(self):
        call(self.http, "DELETE", self.url)


def day(date):
    return {"year": date.year, "month": date.month, "day": date.day}


def problems(http, code):
    """Crash and freeze groups of the last 28 days that include [code]."""
    end = dt.datetime.now(dt.timezone.utc)
    params = {"filter": f"versionCode = {code} AND (errorIssueType = CRASH OR errorIssueType = ANR)", "pageSize": 1000}
    for side, when in (("startTime", end - dt.timedelta(days=28)), ("endTime", end)):
        for part, value in {**day(when), "hours": when.hour}.items():
            params[f"interval.{side}.{part}"] = value
    found = []
    while True:
        page = call(http, "GET", f"{REPORTING}/errorIssues:search", params=params)
        found += page.get("errorIssues", [])
        if not page.get("nextPageToken"):
            return found
        params["pageToken"] = page["nextPageToken"]


def is_used(http, code):
    """Whether Play reports anyone using [code] on at least two days."""
    info = call(http, "GET", f"{REPORTING}/crashRateMetricSet")
    latest = next(f["latestEndTime"] for f in info["freshnessInfo"]["freshnesses"] if f["aggregationPeriod"] == "DAILY")
    end = dt.date(latest["year"], latest["month"], latest["day"])
    zone = {"timeZone": latest.get("timeZone", {"id": "America/Los_Angeles"})}
    rows = call(http, "POST", f"{REPORTING}/crashRateMetricSet:query", json={
        "timelineSpec": {"aggregationPeriod": "DAILY",
                         "startTime": {**day(end - dt.timedelta(days=14)), **zone}, "endTime": {**day(end), **zone}},
        "dimensions": ["versionCode"], "metrics": ["distinctUsers"], "filter": f"versionCode = {code}",
    }).get("rows", [])
    return len(rows) >= 2


# ── Commands ─────────────────────────────────────────────────────────────────

def gradle_version():
    text = open("app/build.gradle").read()
    return int(re.search(r"versionCode\s+(\d+)", text)[1]), re.search(r'versionName\s+"([^"]+)"', text)[1]


def age_in_days(code):
    """Days since this versionCode was merged."""
    stamp = subprocess.check_output(
        ["git", "log", "--first-parent", "-m", "-S", f"versionCode {code}", "--format=%ct", "--", "app/build.gradle"],
        text=True).split()
    if not stamp:
        raise SystemExit(f"versionCode {code} isn't in the git history: not touching its rollout.")
    return (dt.datetime.now().timestamp() - int(stamp[-1])) / 86400


def output(**values):
    with open(os.environ.get("GITHUB_OUTPUT", os.devnull), "a") as file:
        for key, value in values.items():
            print(f"{key}={value}", file=file)


def main(command):
    http = session()
    edit = Edit(http)
    try:
        if command == "check":
            code, name = gradle_version()
            new = code not in edit.codes()
            output(new=str(new).lower())
            print(f"{name} ({code}) is {'new: releasing it' if new else 'already on Play: nothing to release'}")
        elif command == "start":
            code, name = gradle_version()
            notes = open(NOTES).read().strip()
            releases = started(edit.production(), code, name, notes)
            if releases is None:
                print(f"{name} ({code}) is already in Production, or something newer is")
                return
            edit.set_production(releases)
            edit.commit()
            edit = None
            print(f"{name} ({code}) sent to Production at {START_FRACTION:.0%}")
        elif command == "advance":
            release = running(edit.production())
            if release is None:
                print("No rollout is running")
                return
            code, name = max(int(c) for c in release["versionCodes"]), release.get("name", "?")
            action = decide(age_in_days(code), is_used(http, code), new_problem_count(problems(http, code), code))
            output(action=action, name=name)
            if action == "raise":
                edit.set_production(finished(release))
                edit.commit()
                edit = None
            print(f"{name} ({code}): {action}")
        elif command == "probe":
            releases = edit.production()
            print("read tracks: ok,", [(r.get("name"), r["status"], r.get("userFraction")) for r in releases])
            edit.codes()
            print("read bundles: ok")
            release = running(releases)
            if release:
                edit.set_production(finished(release))
                edit.validate()
                print("validate a full rollout (not committed): ok")
                code = int(release["versionCodes"][0])
                print("age:", round(age_in_days(code), 1), "days")
                problems(http, code)
                print("read crashes: ok")
                is_used(http, code)
                print("read usage: ok")
        else:
            raise SystemExit(__doc__)
    finally:
        if edit:
            edit.discard()


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "")
