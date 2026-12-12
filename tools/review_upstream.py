"""Generate a review checkpoint without running or merging upstream code."""
import json
import re
import subprocess
from pathlib import Path

REPO = "HeliBorg/HeliBoard"
CHECKPOINT = Path("docs/upstream-review.md")


def api(path):
    return json.loads(subprocess.check_output(["gh", "api", f"repos/{REPO}/{path}"]))


def revision(value):
    if not re.fullmatch("[0-9a-f]{40}", value):
        raise ValueError("Invalid upstream revision")
    return value


def review(path=CHECKPOINT, fetch=api):
    previous = revision(re.search(r"`([0-9a-f]{40})`", path.read_text())[1])
    current = revision(fetch("commits/main")["sha"])
    if current == previous:
        print("Upstream unchanged", current)
        return
    diff = fetch(f"compare/{previous}...{current}")
    if diff["status"] != "ahead":
        raise ValueError("Upstream history diverged. Inspect the checkpoint manually.")
    files = [f["filename"] for f in diff["files"]]
    counts = {
        "Input and keyboard": sum("/java/" in f and "/test/" not in f for f in files),
        "Tests": sum("/test/" in f or "/androidTest/" in f for f in files),
        "Resources": sum("/res/" in f for f in files),
        "Layouts and assets": sum("/assets/" in f for f in files),
        "Store listings": sum(f.startswith("fastlane/") for f in files),
    }
    report = "\n".join(f"- {name} ({count} files)" for name, count in counts.items())
    path.write_text(f"""# HeliBoard review checkpoint

Last observed upstream commit

`{current}`

[Compare {int(diff['total_commits'])} commits on GitHub](https://github.com/{REPO}/compare/{previous}...{current})

## Review areas

{report}

The GitHub comparison lists at most 300 files. Inspect the full diff for large updates.
This checkpoint tracks review only. No upstream code has been imported.
""")


if __name__ == "__main__":
    review()
