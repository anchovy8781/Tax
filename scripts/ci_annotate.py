"""빌드 로그에서 핵심 오류만 뽑아 GitHub 어노테이션으로 낸다."""
import re
import sys

seen = set()
for path in sys.argv[1:]:
    try:
        lines = open(path, encoding="utf-8", errors="replace").read().splitlines()
    except OSError:
        continue
    for i, line in enumerate(lines):
        msg = None
        m = re.match(r"e: file://(\S+?):(\d+):(\d+) (.*)", line)
        if m:
            print(f"::error file={m.group(1).split('/tax/')[-1].split('/Tax/')[-1]},line={m.group(2)}::{m.group(4)[:300]}")
            continue
        if line.startswith("e: ") or "FAILED" in line or line.startswith("* What went wrong"):
            msg = " | ".join(x.strip() for x in lines[i:i + 3])[:400]
        if msg and msg not in seen:
            seen.add(msg)
            print(f"::error::{msg}")
