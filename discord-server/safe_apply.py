"""A careful wrapper round the Discord client for setup_rest.py.

* Dry run: reads work, writes are only listed, so you see exactly what an update would change.
* Real run: a PATCH that wouldn't change anything is skipped, so re-running setup doesn't rewrite the whole server.
"""
from __future__ import annotations

import itertools

# Sent to Discord but never returned under this name, so they can't be compared.
SAME = {"emoji_name", "enabled"}


def _norm(v):
    """Values as Discord compares them: "" and None are the same, ids and permission numbers are strings."""
    if v is None or v == "" or v == []:
        return None
    if isinstance(v, bool):
        return v
    if isinstance(v, (int, float)):
        return str(v)
    return v


def differs(want, have) -> bool:
    """True if ``have`` lacks anything in ``want``. Extra keys Discord adds on its own don't count."""
    if isinstance(want, dict):
        if not isinstance(have, dict):
            return _norm(have) is not None or any(_norm(v) is not None for v in want.values())
        return any(differs(v, have.get(k)) for k, v in want.items() if k not in SAME)
    if isinstance(want, list):
        have = have if isinstance(have, list) else []
        if len(want) != len(have):
            return True
        if all(isinstance(x, str) for x in want + have):   # role and channel id lists: any order
            return sorted(want) != sorted(have)
        if want and isinstance(want[0], dict) and "id" in want[0] and "allow" in want[0]:   # permission overwrites: any order
            by = {h["id"]: h for h in have}
            return any(w["id"] not in by or differs(w, by[w["id"]]) for w in want)
        return any(differs(w, h) for w, h in zip(want, have))
    return _norm(want) != _norm(have)


def changed_keys(want: dict, have: dict) -> list[str]:
    return [k for k, v in want.items() if k not in SAME and differs(v, have.get(k))]


class SafeApply:
    def __init__(self, api, dry: bool):
        self.api, self.dry, self.log, self.fake = api, dry, [], itertools.count(1)

    def current(self, path: str):
        """The object a PATCH would change, or None if it has no single-object GET."""
        parts = path.strip("/").split("/")
        try:
            if "roles" in parts:
                if parts[-1] == "roles":
                    return None
                return next((r for r in self.api("GET", "/" + "/".join(parts[:-1])) if r["id"] == parts[-1]), None)
            return self.api("GET", path)
        except RuntimeError:
            return None

    def __call__(self, method: str, path: str, body=None):
        if method == "GET":
            return self.api(method, path)
        if method == "PATCH" and isinstance(body, dict):
            have = self.current(path)
            if have is not None:
                keys = changed_keys(body, have)
                if not keys:
                    return have
                name = have.get("name") or (have.get("embeds") or [{}])[-1].get("title") or path
                self.log.append(f"change {path} ({name}): {', '.join(keys)}")
                if self.dry:
                    return {**have, **{k: v for k, v in body.items() if k not in ("embeds", "components")}}
                return self.api(method, path, body)
        what = body if isinstance(body, list) else (body or {}).get("name") or ((body or {}).get("embeds") or [{}])[-1].get("title", "")
        self.log.append(f"{method} {path} {what}")
        if self.dry:
            return {"id": f"new-{next(self.fake)}", "type": 0, "pinned": True, "name": "", "position": 1, **(body if isinstance(body, dict) else {})}
        return self.api(method, path, body)
