#!/usr/bin/env python3
"""Generate Cjk.kt: CJK helpers + Traditional-to-Simplified table from OpenCC.

The table maps 1 char -> 1 char. Only pairs where the simplified form differs
are kept. Verified against OpenCC t2s (the reference implementation).
"""
import io
import os

from opencc import OpenCC

cc = OpenCC("t2s")

RANGES = [
    (0x3400, 0x4DBF),   # CJK Extension A
    (0x4E00, 0x9FFF),   # CJK Unified Ideographs
    (0xF900, 0xFAFF),   # CJK Compatibility Ideographs
]

pairs = []
for lo, hi in RANGES:
    for cp in range(lo, hi + 1):
        ch = chr(cp)
        conv = cc.convert(ch)
        if len(conv) != 1 or conv == ch:
            continue
        pairs.append((ch, conv))

# de-dup: same traditional char twice shouldn't happen, but be safe
seen = {}
for t, s in pairs:
    seen[t] = s
pairs = sorted(seen.items(), key=lambda x: ord(x[0]))

T = "".join(t for t, _ in pairs)
S = "".join(s for _, s in pairs)
assert len(T) == len(S)

kotlin = f'''package com.zai.apktranslator.translate

/**
 * Tro giup nhan dien chu CJK + bang chuan hoa Phan the -> Gian the.
 *
 * Vi sao can bang nay: ML Kit dich Trung (zh) duoc huan luyen tren chu Gian
 * the. Nhieu APK Trung Quoc (TW/HK) dung chu Phan the — ML Kit thuong "nghe
 * lai" ban Phan the tra ve nguyen van chu Phan (ket qua = chua dich). Chuan
 * hoa ve Gian the TRUOC khi dich khien do tin cay tang manh; ket qua dau ra
 * la tieng Viet nen viec chuyen doi nay khong anh huong ket qua.
 *
 * Bang gom {len(pairs)} cap ky tu 1:1, SINH TU DONG tu OpenCC (t2s) — khong
 * viet tay de tranh sai. Chay lai: scripts/gen_t2s.py
 */
object Cjk {{

    fun hasIdeograph(s: String): Boolean {{
        for (c in s) {{
            if (c in '\\u3400'..'\\u4DBF' || c in '\\u4E00'..'\\u9FFF' ||
                c in '\\uF900'..'\\uFAFF'
            ) return true
        }}
        return false
    }}

    fun hasKana(s: String): Boolean {{
        for (c in s) if (c in '\\u3040'..'\\u30FF' || c in '\\u31F0'..'\\u31FF') return true
        return false
    }}

    fun hasCjkOrKana(s: String): Boolean = hasIdeograph(s) || hasKana(s)

    /** Ty le ky tu Han / tong so chu cai cua [s] (0 neu khong co chu cai). */
    fun letterCjkRatio(s: String): Double {{
        var cjk = 0
        var letters = 0
        for (c in s) {{
            if (c.isLetter()) {{
                letters++
                if (c in '\\u3400'..'\\u4DBF' || c in '\\u4E00'..'\\u9FFF' ||
                    c in '\\uF900'..'\\uFAFF'
                ) cjk++
            }}
        }}
        return if (letters == 0) 0.0 else cjk.toDouble() / letters
    }}
}}

object TraditionalToSimplified {{

    // Phan the (truyen thong)
    private const val T = "{T}"

    // Gian the (don gian hoa) — cung chi so voi T
    private const val S = "{S}"

    val MAP: Map<Char, Char> by lazy {{
        val m = HashMap<Char, Char>(T.length)
        for (i in T.indices) m[T[i]] = S[i]
        m
    }}

    /** Chuyen Phan the sang Gian the. Chuoi khong co chu Phan thi giu nguyen. */
    fun convert(text: String): String {{
        var hit = false
        for (c in text) if (MAP.containsKey(c)) {{ hit = true; break }}
        if (!hit) return text
        val sb = StringBuilder(text.length)
        for (c in text) sb.append(MAP[c] ?: c)
        return sb.toString()
    }}
}}
'''

path = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                    "app", "src", "main", "java", "com", "zai", "apktranslator",
                    "translate", "Cjk.kt")
with io.open(path, "w", encoding="utf-8") as f:
    f.write(kotlin)

print(f"pairs={len(pairs)} file={path} size={len(kotlin)} bytes")
# self-check a few conversions using the same table
mapping = dict(pairs)
tests = ["設置", "導出", "簡體", "登錄", "點擊", "圖片", "內存", "匯率", "聯絡我們"]
ok = all("".join(mapping.get(c, c) for c in t) == cc.convert(t) for t in tests)
print("self-check:", "PASS" if ok else "FAIL")
for t in tests:
    got = "".join(mapping.get(c, c) for c in t)
    print(f"  {t} -> {got} (OpenCC: {cc.convert(t)})")
