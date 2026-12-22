#!/usr/bin/env python3
"""Build a Russian PDF handoff/checklist with embedded DejaVu fonts."""
from __future__ import annotations

from pathlib import Path
from xml.sax.saxutils import escape

from reportlab.lib import colors
from reportlab.lib.enums import TA_CENTER
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle, getSampleStyleSheet
from reportlab.lib.units import mm
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import (
    BaseDocTemplate, Frame, PageTemplate, Paragraph, PageBreak, Spacer,
    KeepTogether,
)

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "TERRAMINE_R12_CHECKLIST_RU.pdf"
SOURCES = [
    ROOT / "R12_HANDOFF_CHECKLIST_RU.md",
    ROOT / "TERRAMINE_R12_PRICE_AND_LEVEL_APPROVAL_RU.txt",
]

FONT_DIR = Path("/usr/share/fonts/truetype/dejavu")
REGULAR = FONT_DIR / "DejaVuSans.ttf"
BOLD = FONT_DIR / "DejaVuSans-Bold.ttf"
if not REGULAR.is_file() or not BOLD.is_file():
    raise SystemExit("DejaVu fonts are required to render Russian text in the PDF.")

pdfmetrics.registerFont(TTFont("TMDejaVu", str(REGULAR)))
pdfmetrics.registerFont(TTFont("TMDejaVu-Bold", str(BOLD)))
pdfmetrics.registerFontFamily("TMDejaVu", normal="TMDejaVu", bold="TMDejaVu-Bold",
                              italic="TMDejaVu", boldItalic="TMDejaVu-Bold")

styles = getSampleStyleSheet()
styles.add(ParagraphStyle(
    name="TMTitle", fontName="TMDejaVu-Bold", fontSize=20, leading=25,
    textColor=colors.HexColor("#171c2b"), alignment=TA_CENTER, spaceAfter=5*mm,
))
styles.add(ParagraphStyle(
    name="TMSub", fontName="TMDejaVu", fontSize=9, leading=13,
    textColor=colors.HexColor("#626b7e"), alignment=TA_CENTER, spaceAfter=7*mm,
))
styles.add(ParagraphStyle(
    name="TMH1", fontName="TMDejaVu-Bold", fontSize=14, leading=18,
    textColor=colors.HexColor("#3a2674"), spaceBefore=5*mm, spaceAfter=2.5*mm,
    keepWithNext=True,
))
styles.add(ParagraphStyle(
    name="TMH2", fontName="TMDejaVu-Bold", fontSize=10.5, leading=14,
    textColor=colors.HexColor("#202944"), spaceBefore=3.5*mm, spaceAfter=1.5*mm,
    keepWithNext=True,
))
styles.add(ParagraphStyle(
    name="TMBody", fontName="TMDejaVu", fontSize=8.2, leading=11.4,
    textColor=colors.HexColor("#222735"), spaceAfter=1.2*mm,
))
styles.add(ParagraphStyle(
    name="TMBullet", fontName="TMDejaVu", fontSize=8.1, leading=11.2,
    leftIndent=4*mm, firstLineIndent=-3*mm, textColor=colors.HexColor("#222735"),
    spaceAfter=0.8*mm,
))
styles.add(ParagraphStyle(
    name="TMTable", fontName="TMDejaVu", fontSize=7.1, leading=9.4,
    leftIndent=2*mm, textColor=colors.HexColor("#283149"),
    spaceAfter=0.6*mm,
))
styles.add(ParagraphStyle(
    name="TMCallout", fontName="TMDejaVu-Bold", fontSize=8.2, leading=11.5,
    textColor=colors.HexColor("#7a4c13"), backColor=colors.HexColor("#fff4d6"),
    borderColor=colors.HexColor("#e2c47b"), borderWidth=0.5,
    borderPadding=6, spaceBefore=2*mm, spaceAfter=2.5*mm,
))


def inline_markup(text: str) -> str:
    value = escape(text)
    value = value.replace("**", "")
    return value.replace("→", "→").replace("×", "×")


def add_line(story, line: str) -> None:
    raw = line.rstrip()
    stripped = raw.strip()
    if not stripped:
        story.append(Spacer(1, 1.1*mm))
        return
    if stripped.startswith("# "):
        story.append(Paragraph(inline_markup(stripped[2:]), styles["TMH1"]))
        return
    if stripped.startswith("## "):
        story.append(Paragraph(inline_markup(stripped[3:]), styles["TMH1"]))
        return
    if stripped.startswith("### "):
        story.append(Paragraph(inline_markup(stripped[4:]), styles["TMH2"]))
        return
    if stripped.startswith("[ ]") or stripped.startswith("[x]") or stripped.startswith("[~]"):
        story.append(Paragraph("• " + inline_markup(stripped), styles["TMBullet"]))
        return
    if stripped.startswith("- "):
        story.append(Paragraph("• " + inline_markup(stripped[2:]), styles["TMBullet"]))
        return
    if stripped.startswith("|"):
        clean = stripped.strip("|").replace("|", "   •   ")
        if set(clean.replace(" ", "")) <= {"-", ":"}:
            return
        story.append(Paragraph(inline_markup(clean), styles["TMTable"]))
        return
    if stripped.startswith("ВАЖНО") or stripped.startswith("Не допускается") or stripped.startswith("Нельзя"):
        story.append(Paragraph(inline_markup(stripped), styles["TMCallout"]))
        return
    story.append(Paragraph(inline_markup(stripped), styles["TMBody"]))


def draw_page(canvas, doc):
    canvas.saveState()
    width, height = A4
    canvas.setStrokeColor(colors.HexColor("#d9dced"))
    canvas.setLineWidth(0.5)
    canvas.line(16*mm, 13*mm, width-16*mm, 13*mm)
    canvas.setFont("TMDejaVu", 7)
    canvas.setFillColor(colors.HexColor("#71798b"))
    canvas.drawString(16*mm, 8.5*mm, "TerraMine V2 • R12 • рабочая документация")
    canvas.drawRightString(width-16*mm, 8.5*mm, f"Страница {doc.page}")
    canvas.restoreState()


def main() -> None:
    for source in SOURCES:
        if not source.is_file():
            raise SystemExit(f"Checklist source missing: {source.name}")
    doc = BaseDocTemplate(
        str(OUT), pagesize=A4,
        leftMargin=17*mm, rightMargin=17*mm,
        topMargin=16*mm, bottomMargin=19*mm,
        title="TerraMine V2 R12 — чек-лист и передача проекта",
        author="TerraMine Project",
    )
    frame = Frame(doc.leftMargin, doc.bottomMargin, doc.width, doc.height, id="normal")
    doc.addPageTemplates([PageTemplate(id="TM", frames=[frame], onPage=draw_page)])
    story = [
        Paragraph("TERRAMINE V2 — R12", styles["TMTitle"]),
        Paragraph("Полный чек-лист, состояние проекта и передача следующему ИИ", styles["TMSub"]),
    ]
    for file_index, source in enumerate(SOURCES):
        if file_index:
            story.append(PageBreak())
            story.append(Paragraph("ЦЕНЫ И УРОВНИ — ЛИСТ УТВЕРЖДЕНИЯ", styles["TMTitle"]))
        for line in source.read_text(encoding="utf-8").splitlines():
            add_line(story, line)
    doc.build(story)
    print(f"Created {OUT} ({OUT.stat().st_size:,} bytes)")


if __name__ == "__main__":
    main()
