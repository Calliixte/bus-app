"""Token-aware, first-order mutation generator for Kotlin source.

The generator deliberately does not need any parser or compiler API: it scans
comments/strings/comments out, then proposes small textual replacements inside
real code. Mutants that do not compile are discarded later by the runner.
"""
from __future__ import annotations

from dataclasses import dataclass
import hashlib
import re
from typing import Iterable, Iterator


CATEGORIES = (
    "boundary",
    "equality",
    "logical",
    "negate",
    "arithmetic",
    "number",
    "string",
    "boolean",
)


@dataclass(frozen=True)
class Token:
    kind: str
    text: str
    start: int
    end: int
    line: int


@dataclass(frozen=True)
class Mutation:
    id: str
    file: str
    start: int
    end: int
    line: int
    column: int
    category: str
    operator: str
    original: str
    replacement: str
    description: str

    def apply(self, source: str) -> str:
        if source[self.start:self.end] != self.original:
            raise ValueError(
                f"source changed under mutation {self.id} "
                f"({self.file}:{self.line})"
            )
        return source[:self.start] + self.replacement + source[self.end:]


MULTI_OPS = (
    "===",
    "!==",
    "..<",
    "?:",
    "?.",
    "!!",
    "->",
    "..",
    "::",
    "<=",
    ">=",
    "==",
    "!=",
    "&&",
    "||",
    "++",
    "--",
    "+=",
    "-=",
    "*=",
    "/=",
    "%=",
    "<<",
    ">>",
)

SINGLE_OPS = set("+-*/%<>=!&|?:.()[]{},;@#")


def _skip_block_comment(text: str, i: int) -> int:
    """Return index after a (possibly nested) Kotlin block comment."""
    n = len(text)
    depth = 0
    while i < n:
        if text.startswith("/*", i):
            depth += 1
            i += 2
        elif text.startswith("*/", i):
            depth -= 1
            i += 2
            if depth == 0:
                return i
        else:
            i += 1
    return n


def _skip_line_comment(text: str, i: int) -> int:
    n = len(text)
    j = text.find("\n", i)
    return n if j < 0 else j


def _skip_char(text: str, i: int) -> int:
    n = len(text)
    j = i + 1
    if j < n and text[j] == "\\":
        j += 2
    else:
        j += 1
    while j < n and text[j] != "'" and text[j] != "\n":
        if text[j] == "\\":
            j += 1
        j += 1
    return min(n, j + 1)


def _skip_template_expr(text: str, i: int) -> int:
    """Skip the body of a ${...} template starting just after `${`."""
    n = len(text)
    depth = 1
    while i < n and depth > 0:
        ch = text[i]
        if ch == '"':
            if text.startswith('"""', i):
                i = _skip_raw_string(text, i)
            else:
                i = _skip_string(text, i)
        elif ch == "'":
            i = _skip_char(text, i)
        elif text.startswith("//", i):
            i = _skip_line_comment(text, i)
        elif text.startswith("/*", i):
            i = _skip_block_comment(text, i)
        elif ch == "{":
            depth += 1
            i += 1
        elif ch == "}":
            depth -= 1
            i += 1
        else:
            i += 1
    return i


def _skip_string(text: str, i: int) -> int:
    n = len(text)
    j = i + 1
    while j < n:
        ch = text[j]
        if ch == "\\":
            j += 2
        elif ch == '"':
            return j + 1
        elif ch == "$" and j + 1 < n and text[j + 1] == "{":
            j = _skip_template_expr(text, j + 2)
        else:
            j += 1
    return n


def _skip_raw_string(text: str, i: int) -> int:
    n = len(text)
    j = i + 3
    while j < n:
        if text.startswith('"""', j):
            # Kotlin allows extra quotes at the end; consume them all.
            while j < n and text[j] == '"':
                j += 1
            return j
        if text[j] == "$" and j + 1 < n and text[j + 1] == "{":
            j = _skip_template_expr(text, j + 2)
        else:
            j += 1
    return n


def _scan_number(text: str, i: int) -> tuple[int, str]:
    n = len(text)
    if text.startswith(("0x", "0X"), i):
        m = re.match(r"0[xX][0-9a-fA-F_]+[uUlL]*", text[i:])
        if m:
            return i + len(m.group(0)), "number"
    if text.startswith(("0b", "0B"), i):
        m = re.match(r"0[bB][01_]+[uUlL]*", text[i:])
        if m:
            return i + m.end(), "number"
    m = re.match(
        r"[0-9][0-9_]*(?:\.[0-9][0-9_]*)?(?:[eE][+-]?[0-9_]+)?"
        r"(?:[fFdD]|[uU][lL]?|[lL][uU]?|[lL])?",
        text[i:],
    )
    if not m:
        return i + 1, "number"
    raw = m.group(0)
    is_float = bool(re.search(r"[.eEfFdD]", raw))
    if is_float:
        return i + len(raw), "number_float"
    return i + len(raw), "number"


def lex(text: str) -> list[Token]:
    tokens: list[Token] = []
    n = len(text)
    i = 0
    line = 1
    while i < n:
        ch = text[i]
        if ch in " \t\r":
            i += 1
            continue
        if ch == "\n":
            line += 1
            i += 1
            continue
        if text.startswith("//", i):
            i = _skip_line_comment(text, i)
            continue
        if text.startswith("/*", i):
            j = _skip_block_comment(text, i)
            line += text.count("\n", i, j)
            i = j
            continue
        if text.startswith('"""', i):
            j = _skip_raw_string(text, i)
            tokens.append(Token("raw_string", text[i:j], i, j, line))
            line += text.count("\n", i, j)
            i = j
            continue
        if ch == '"':
            j = _skip_string(text, i)
            tokens.append(Token("string", text[i:j], i, j, line))
            line += text.count("\n", i, j)
            i = j
            continue
        if ch == "'":
            j = _skip_char(text, i)
            tokens.append(Token("char", text[i:j], i, j, line))
            line += text.count("\n", i, j)
            i = j
            continue
        if ch == "`":
            j = text.find("`", i + 1)
            j = n if j < 0 else j + 1
            tokens.append(Token("ident", text[i:j], i, j, line))
            i = j
            continue
        if ch.isalpha() or ch == "_":
            j = i + 1
            while j < n and (text[j].isalnum() or text[j] == "_"):
                j += 1
            tokens.append(Token("ident", text[i:j], i, j, line))
            i = j
            continue
        if ch.isdigit():
            j, kind = _scan_number(text, i)
            tokens.append(Token(kind, text[i:j], i, j, line))
            i = j
            continue
        matched = False
        for op in MULTI_OPS:
            if text.startswith(op, i):
                tokens.append(Token("op", op, i, i + len(op), line))
                i += len(op)
                matched = True
                break
        if matched:
            continue
        if ch in SINGLE_OPS:
            tokens.append(Token("op", ch, i, i + 1, line))
            i += 1
            continue
        # Any unfamiliar character is preserved as an opaque token so offsets
        # stay exact; it is never mutated.
        tokens.append(Token("other", ch, i, i + 1, line))
        i += 1
    return tokens


def _col(text: str, offset: int) -> int:
    nl = text.rfind("\n", 0, offset)
    return offset - nl if nl >= 0 else offset + 1


def _mutation_id(relfile: str, start: int, end: int, replacement: str) -> str:
    payload = f"{relfile}\0{start}\0{end}\0{replacement}".encode("utf-8")
    return hashlib.sha1(payload).hexdigest()[:12]


def _parse_int_literal(raw: str) -> tuple[int, int, str] | None:
    """Return (value, base, suffix) for an integer literal."""
    lower = raw.lower()
    suffix = ""
    core = raw
    while core and core[-1] in "uUlL":
        suffix = core[-1] + suffix
        core = core[:-1]
    if not core:
        return None
    try:
        if core.lower().startswith("0x"):
            return int(core.replace("_", ""), 16), 16, suffix
        if core.lower().startswith("0b"):
            return int(core.replace("_", ""), 2), 2, suffix
        return int(core.replace("_", ""), 10), 10, suffix
    except ValueError:
        return None


def _mutations_for_token(
    text: str,
    relfile: str,
    tokens: list[Token],
    index: int,
    categories: set[str],
) -> Iterator[Mutation]:
    tok = tokens[index]
    prev = tokens[index - 1] if index > 0 else None
    nxt = tokens[index + 1] if index + 1 < len(tokens) else None

    def emit(category: str, operator: str, replacement: str, description: str) -> Iterator[Mutation]:
        if category not in categories or replacement == tok.text:
            return
        yield Mutation(
            id=_mutation_id(relfile, tok.start, tok.end, replacement),
            file=relfile,
            start=tok.start,
            end=tok.end,
            line=tok.line,
            column=_col(text, tok.start),
            category=category,
            operator=operator,
            original=tok.text,
            replacement=replacement,
            description=description,
        )

    if tok.kind == "op":
        mapping = {
            "<": ("boundary", "boundary:<-><=", "<="),
            "<=": ("boundary", "boundary:<=-><", "<"),
            ">": ("boundary", "boundary:>->>=", ">="),
            ">=": ("boundary", "boundary:>=->>", ">"),
            "==": ("equality", "equality:==->!=", "!="),
            "!=": ("equality", "equality:!=->==", "=="),
            "===": ("equality", "equality:===-=!=", "!=="),
            "!==": ("equality", "equality:!==-==", "==="),
            "&&": ("logical", "logical:&&->||", "||"),
            "||": ("logical", "logical:||->&&", "&&"),
            "+": ("arithmetic", "arithmetic:+->-", "-"),
            "-": ("arithmetic", "arithmetic:-->+", "+"),
            "*": ("arithmetic", "arithmetic:*->/", "/"),
            "/": ("arithmetic", "arithmetic:/->*", "*"),
            "%": ("arithmetic", "arithmetic:%->*", "*"),
            "!": ("negate", "negate:remove!", ""),
        }
        if tok.text in mapping:
            category, operator, replacement = mapping[tok.text]
            if tok.text == "!":
                # Do not turn `!in` / `!is` into invalid syntax, and only
                # remove prefix negation, not a dangling operator.
                if nxt is not None and nxt.text in {"in", "is", "="}:
                    return
                if prev is not None and prev.kind in {"ident", "number"} and prev.text not in {
                    "return", "if", "else", "while", "when", "in", "is", "as"
                }:
                    return
                if prev is not None and prev.text in {")", "]", "}"}:
                    return
            desc = f"{tok.text!r} -> {replacement!r}"
            yield from emit(category, operator, replacement, desc)

    elif tok.kind == "ident" and tok.text in {"true", "false"}:
        replacement = "false" if tok.text == "true" else "true"
        yield from emit(
            "boolean",
            f"boolean:{tok.text}->{replacement}",
            replacement,
            f"{tok.text} -> {replacement}",
        )

    elif tok.kind == "number":
        parsed = _parse_int_literal(tok.text)
        if parsed is not None:
            value, base, suffix = parsed
            for delta in (1, -1):
                new_value = value + delta
                if suffix and "u" in suffix.lower() and new_value < 0:
                    continue
                if base == 16:
                    core = f"0x{new_value:x}"
                elif base == 2:
                    core = f"0b{new_value:b}"
                else:
                    core = str(new_value)
                replacement = core + suffix
                yield from emit(
                    "number",
                    f"number:{delta:+d}",
                    replacement,
                    f"{tok.text} -> {replacement}",
                )

    elif tok.kind == "string":
        # Skip templates and huge literals; keep simple double-quoted strings.
        if "$" in tok.text or len(tok.text) > 160:
            return
        replacement = tok.text[:-1] + "X\""
        yield from emit(
            "string",
            "string:append-X",
            replacement,
            f"{tok.text} -> {replacement}",
        )


def generate_mutations(
    source: str,
    relfile: str,
    categories: Iterable[str] | None = None,
) -> list[Mutation]:
    cats = set(categories) if categories else set(CATEGORIES)
    unknown = cats - set(CATEGORIES)
    if unknown:
        raise ValueError(f"unknown mutation categories: {sorted(unknown)}")
    tokens = lex(source)
    seen: set[tuple[int, int, str]] = set()
    out: list[Mutation] = []
    for idx in range(len(tokens)):
        for mutation in _mutations_for_token(source, relfile, tokens, idx, cats):
            key = (mutation.start, mutation.end, mutation.replacement)
            if key in seen:
                continue
            seen.add(key)
            out.append(mutation)
    return out
