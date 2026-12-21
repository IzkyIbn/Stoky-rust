"""stoky_core: inti logika Stoky (port dari JavaScript) untuk tools & backend Python."""
from .csvutil import parse_csv_rows, detect_csv_delimiter, serialize_csv, sanitize_csv_filename, build_stock_csv_template, CsvError
from .category import detect_category
from .stock import status_of, threshold_low, threshold_safe
from .backup import parse_backup_text, backup_slug, BackupError
from .receipt import analyze_receipt_text, analyze_ai_photos, score_ocr_candidate
from .jsnum import rp

__version__ = "1.1.0"
