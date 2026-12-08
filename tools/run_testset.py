#!/usr/bin/env python3
"""Прогон тестового набора prototype/testset через работающий сервис (ТЗ, этап 2).

Отправляет каждое фото из expected.json в сервис и сравнивает ответ с эталоном
(правила сравнения — как в прототипе: expect, expect_failed_any, expect_overall).
Только стандартная библиотека Python 3.9+.

Через API внешних систем (фото сохраняется в хранилище, запись в журнале с системой):
  PHOTO_CLIENT_ID=hr-portal PHOTO_CLIENT_SECRET=... python3 tools/run_testset.py --url http://localhost:8080

Через открытую тестовую страницу (без ключей; действует лимит PUBLIC_RATE_LIMIT_PER_MIN —
скрипт ждёт по заголовку Retry-After):
  python3 tools/run_testset.py --url http://localhost:8080

Код выхода 0 — все фото совпали с эталоном, 1 — есть расхождения, 2 — сервис недоступен.
"""
from __future__ import annotations

import argparse
import http.cookiejar
import json
import os
import sys
import time
import urllib.error
import urllib.request
import uuid
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FAILED = "failed"
TYPES = ["format", "quality", "lighting_color", "background", "headwear",
         "head_position", "gaze_expression", "face_eyes", "glasses"]
MIME = {".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".png": "image/png", ".webp": "image/webp"}


class Client:
    def __init__(self, base: str, client_id: str | None, secret: str | None, timeout: float):
        self.base = base.rstrip("/")
        self.client_id, self.secret, self.timeout = client_id, secret, timeout
        self.jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))

    @property
    def via_api(self) -> bool:
        return bool(self.client_id and self.secret)

    def prepare(self) -> None:
        """Для открытой страницы нужен CSRF-токен из cookie XSRF-TOKEN (его выдаёт любой GET)."""
        try:
            self.opener.open(self.base + "/api/public/test-types", timeout=self.timeout).close()
        except urllib.error.HTTPError:
            pass  # сервис отвечает — этого достаточно

    def _xsrf(self) -> str | None:
        return next((c.value for c in self.jar if c.name == "XSRF-TOKEN"), None)

    def check(self, path: Path) -> dict:
        boundary = uuid.uuid4().hex
        body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{path.name}\"\r\n"
                f"Content-Type: {MIME.get(path.suffix.lower(), 'application/octet-stream')}\r\n\r\n").encode()
        body += path.read_bytes() + f"\r\n--{boundary}--\r\n".encode()
        url = self.base + ("/api/v1/check?meta=true" if self.via_api else "/api/public/check?meta=true")
        headers = {"Content-Type": f"multipart/form-data; boundary={boundary}", "Accept": "application/json"}
        if self.via_api:
            headers.update({"X-Client-Id": self.client_id, "X-Client-Secret": self.secret})
        elif self._xsrf():
            headers["X-XSRF-TOKEN"] = self._xsrf()

        for attempt in range(6):
            req = urllib.request.Request(url, data=body, headers=headers, method="POST")
            started = time.monotonic()
            try:
                with self.opener.open(req, timeout=self.timeout) as r:
                    res = json.loads(r.read())
                    res.setdefault("meta", {})["client_ms"] = int((time.monotonic() - started) * 1000)
                    return res
            except urllib.error.HTTPError as e:
                problem = _json(e.read())
                if e.code in (429, 503) and attempt < 5:
                    wait = min(int(e.headers.get("Retry-After") or 30), 90)
                    print(f"    … {e.code} {problem.get('code', '')}: ждём {wait} с", file=sys.stderr)
                    time.sleep(wait)
                    continue
                return {"error": f"HTTP {e.code} {problem.get('code', '')}: {problem.get('detail', '')}".strip()}
        return {"error": "превышено число повторов"}


def _json(raw: bytes) -> dict:
    try:
        v = json.loads(raw)
        return v if isinstance(v, dict) else {}
    except ValueError:
        return {}


def compare(case: dict, res: dict, per_type: dict) -> list[str]:
    got = {c["test_type"]: c["result"] for c in res["checks"]}
    mismatches = []
    for tt, exp in case.get("expect", {}).items():
        per_type[tt][1] += 1
        if got.get(tt) == exp:
            per_type[tt][0] += 1
        else:
            mismatches.append(f"{tt}: ожидалось {exp}, получено {got.get(tt)}")
    any_failed = case.get("expect_failed_any")
    if any_failed and not any(got.get(t) == FAILED for t in any_failed):
        mismatches.append("ожидался failed хотя бы в одном из: " + ", ".join(any_failed))
    exp_overall = case.get("expect_overall")
    if exp_overall and res["overall"] != exp_overall:
        mismatches.append(f"итог: ожидалось {exp_overall}, получено {res['overall']}")
    return mismatches


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--url", default=os.environ.get("PHOTO_URL", "http://localhost:8080"), help="адрес сервиса")
    p.add_argument("--dir", default=str(ROOT / "prototype" / "testset"), help="папка с expected.json")
    p.add_argument("--only", help="подстрока id или код требования (format, glasses, …)")
    p.add_argument("--out", default=str(ROOT / "tools" / "results" / "testset-report.json"), help="файл отчёта")
    p.add_argument("--timeout", type=float, default=150, help="таймаут одного запроса, с")
    a = p.parse_args(argv)

    root = Path(a.dir)
    cases = json.loads((root / "expected.json").read_text(encoding="utf-8"))["cases"]
    if a.only:
        cases = [c for c in cases if a.only in c["id"] or a.only == c["requirement"]]
    client = Client(a.url, os.environ.get("PHOTO_CLIENT_ID"), os.environ.get("PHOTO_CLIENT_SECRET"), a.timeout)
    try:
        client.prepare()
    except (urllib.error.URLError, OSError) as e:
        print(f"Сервис {a.url} недоступен: {e}", file=sys.stderr)
        return 2
    print(f"Тестовый набор: {len(cases)} фото → {a.url} ({'API систем' if client.via_api else 'открытая страница'})\n",
          file=sys.stderr)

    rows, raw, per_type, verdict_ok, model = [], [], defaultdict(lambda: [0, 0]), 0, None
    for i, case in enumerate(cases, 1):
        res = client.check(root / case["file"])
        raw.append({"id": case["id"], **res})
        row = {"id": case["id"], "requirement": case["requirement"], "label": case["label"]}
        if "error" in res:
            row.update(passed=False, mismatches=[res["error"]])
            print(f"  ! [{i}/{len(cases)}] {case['id']}: {res['error']}", file=sys.stderr)
        else:
            meta = res.get("meta", {})
            model = model or meta.get("model")
            mismatches = compare(case, res, per_type)
            if case.get("expect_overall") and res["overall"] == case["expect_overall"]:
                verdict_ok += 1
            row.update(passed=not mismatches, mismatches=mismatches, overall=res["overall"],
                       requestId=res.get("requestId"), duration_ms=meta.get("duration_ms"),
                       failed=[f"{c['test_type']}: {c['comment']}" for c in res["checks"] if c["result"] == FAILED])
            mark = "✔" if not mismatches else "✘"
            print(f"  {mark} [{i}/{len(cases)}] {case['id']}  ({meta.get('duration_ms', '?')} мс)", file=sys.stderr)
        rows.append(row)

    passed = sum(r["passed"] for r in rows)
    with_overall = sum(1 for c in cases if c.get("expect_overall"))
    summary = {
        "url": a.url,
        "model": model,
        "cases": len(rows),
        "cases_passed": passed,
        "overall_verdict_accuracy": f"{verdict_ok}/{with_overall}",
        "per_test_type": {t: f"{per_type[t][0]}/{per_type[t][1]}" for t in TYPES if per_type[t][1]},
    }

    print("\n" + "=" * 78, file=sys.stderr)
    for r in rows:
        print(f"[{'PASS' if r['passed'] else 'FAIL'}] {r['id']}", file=sys.stderr)
        for m in r["mismatches"]:
            print(f"        - {m}", file=sys.stderr)
    print("=" * 78, file=sys.stderr)
    print(f"Совпало с эталоном: {passed}/{len(rows)} фото; итоговый вердикт: {summary['overall_verdict_accuracy']}",
          file=sys.stderr)
    for t, v in summary["per_test_type"].items():
        print(f"  {t:<16} {v}", file=sys.stderr)

    out = Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps({"summary": summary, "cases": rows, "raw": raw}, ensure_ascii=False, indent=2),
                   encoding="utf-8")
    print(f"\nОтчёт: {out}", file=sys.stderr)
    return 0 if passed == len(rows) else 1


if __name__ == "__main__":
    sys.exit(main())
