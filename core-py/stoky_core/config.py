import re

CATS = ["LCD", "Baterai", "Fleksibel", "Papan Cas", "Tombol Luar", "Aksesoris", "Lainnya"]


def rx(p, flags=0):
    return re.compile(p, flags | re.ASCII)


_I = re.I
PHONE_BRAND_ALIASES = [
    ("Oppo", rx(r"\boppo\b", _I)), ("Vivo", rx(r"\bvivo\b", _I)), ("Realme", rx(r"real\s*me|relme|relmer", _I)),
    ("Xiaomi", rx(r"xiaomi|redmi|\bpoco\b|pocophone", _I)), ("Samsung", rx(r"samsung|galaxy", _I)), ("Infinix", rx(r"infinix", _I)),
    ("iPhone", rx(r"iphone|\bapple\b", _I)), ("Tecno", rx(r"\btecno\b", _I)), ("itel", rx(r"\bitel\b", _I)),
    ("Huawei", rx(r"huawei|honor", _I)), ("Asus", rx(r"\basus\b|zenfone|rog phone", _I)), ("Lenovo", rx(r"lenovo|\blegion\b|legion duel", _I)),
    ("Motorola", rx(r"motorola|\bmoto\b|moto\s*[gexz]\s*\d", _I)), ("Nokia", rx(r"\bnokia\b", _I)), ("Sony", rx(r"sony|xperia", _I)),
    ("Google Pixel", rx(r"google pixel|pixel\s*[0-9]", _I)),
]
PART_BRAND_ALIASES = [
    ("Black Meetoo", rx(r"black\s*meetoo|\bmeetoo\b", _I)), ("ORI Super", rx(r"\bori\s*super\b", _I)),
    ("ORI 120%", rx(r"\bori\s*120\s*%", _I)),
]
BRANDS = [b for b, _ in PHONE_BRAND_ALIASES]


def phone_brands_in(text):
    return [b for b, r in PHONE_BRAND_ALIASES if r.search(text)]


def part_brands_in(text):
    return [b for b, r in PART_BRAND_ALIASES if r.search(text)]
