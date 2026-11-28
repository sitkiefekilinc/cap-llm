"""
CAP-LLMs Desktop Dashboard
Connects to the phone's ResultHttpServer via Wi-Fi and displays analysis results.

Usage:
    python dashboard.py
    pip install PyQt6 matplotlib requests numpy
"""

import sys
import json
import requests
from PyQt6.QtWidgets import (
    QApplication, QMainWindow, QWidget, QVBoxLayout, QHBoxLayout,
    QLabel, QLineEdit, QPushButton, QTabWidget, QScrollArea,
    QFrame, QSplitter, QTextEdit, QComboBox, QSizePolicy,
    QMessageBox, QGroupBox, QGridLayout
)
from PyQt6.QtCore import Qt, QThread, pyqtSignal, QTimer
from PyQt6.QtGui import QFont, QColor, QPalette
import matplotlib
matplotlib.use("QtAgg")
from matplotlib.backends.backend_qtagg import FigureCanvasQTAgg as FigureCanvas
from matplotlib.figure import Figure
import numpy as np

DEFAULT_PORT = 8765
DARK_BG = "#0e1116"
CARD_BG = "#161b22"
BORDER = "#30363d"
ACCENT = "#4a8bf0"
GREEN = "#3fb950"
ORANGE = "#f0883e"
PURPLE = "#a371f7"
TEXT = "#e6edf3"
MUTED = "#8b949e"


# ── Fetch worker ──────────────────────────────────────────────────────────────

class FetchWorker(QThread):
    done = pyqtSignal(dict)
    error = pyqtSignal(str)

    def __init__(self, base_url: str, endpoint: str, parent=None):
        super().__init__(parent)
        self.base_url = base_url
        self.endpoint = endpoint

    def run(self):
        try:
            r = requests.get(f"{self.base_url}{self.endpoint}", timeout=8)
            r.raise_for_status()
            self.done.emit({"data": r.json(), "endpoint": self.endpoint})
        except Exception as e:
            self.error.emit(str(e))


# ── Chart canvas ──────────────────────────────────────────────────────────────

class ChartCanvas(FigureCanvas):
    def __init__(self, title: str, labels: list, values: list,
                 unit: str = "", higher_is_better: bool = True, parent=None):
        fig = Figure(figsize=(5, 3.2), facecolor=CARD_BG)
        super().__init__(fig)
        self.setParent(parent)
        ax = fig.add_subplot(111)
        ax.set_facecolor(CARD_BG)

        colors = []
        if higher_is_better:
            max_v = max(values) if values else 1
            for v in values:
                ratio = v / max_v if max_v else 0
                colors.append(ACCENT if ratio >= 0.85 else (GREEN if ratio >= 0.6 else MUTED))
        else:
            min_v = min(values) if values else 1
            for v in values:
                ratio = min_v / v if v else 1
                colors.append(GREEN if ratio >= 0.85 else (ACCENT if ratio >= 0.6 else MUTED))

        bars = ax.barh(labels, values, color=colors, height=0.55)
        ax.set_title(title, color=TEXT, fontsize=11, fontweight="bold", pad=8)
        ax.tick_params(colors=MUTED, labelsize=8)
        ax.spines[:].set_color(BORDER)
        ax.set_xlabel(unit, color=MUTED, fontsize=8)

        for bar, val in zip(bars, values):
            ax.text(
                bar.get_width() + max(values) * 0.01 if values else 0,
                bar.get_y() + bar.get_height() / 2,
                f"{val:.1f}",
                va="center", ha="left", color=TEXT, fontsize=8
            )

        fig.tight_layout(pad=1.2)
        self.setSizePolicy(QSizePolicy.Policy.Expanding, QSizePolicy.Policy.Fixed)
        self.setFixedHeight(220)


# ── Styled helpers ────────────────────────────────────────────────────────────

def card(content: QWidget) -> QFrame:
    f = QFrame()
    f.setFrameShape(QFrame.Shape.StyledPanel)
    f.setStyleSheet(f"background:{CARD_BG};border:1px solid {BORDER};border-radius:12px;")
    lay = QVBoxLayout(f)
    lay.addWidget(content)
    return f


def label(text: str, size: int = 13, bold: bool = False, color: str = TEXT) -> QLabel:
    lb = QLabel(text)
    font = QFont("Segoe UI", size)
    font.setBold(bold)
    lb.setFont(font)
    lb.setStyleSheet(f"color:{color};background:transparent;border:none;")
    lb.setWordWrap(True)
    return lb


def section_title(text: str) -> QLabel:
    return label(text, size=15, bold=True, color=ACCENT)


# ── Tabs ──────────────────────────────────────────────────────────────────────

class OverviewTab(QScrollArea):
    def __init__(self, parent=None):
        super().__init__(parent)
        self.setWidgetResizable(True)
        self.setStyleSheet(f"background:{DARK_BG};border:none;")
        self._container = QWidget()
        self._container.setStyleSheet(f"background:{DARK_BG};")
        self._layout = QVBoxLayout(self._container)
        self._layout.setSpacing(16)
        self._layout.setContentsMargins(16, 16, 16, 16)
        self._layout.addStretch()
        self.setWidget(self._container)

    def load(self, data: dict):
        while self._layout.count() > 1:
            item = self._layout.takeAt(0)
            if item.widget():
                item.widget().deleteLater()

        summary = data.get("summary", {})
        best = summary.get("bestOverall", "—")
        rec = summary.get("recommendation", "—")

        # Best model banner
        banner = QFrame()
        banner.setStyleSheet(f"background:{ACCENT}22;border:1px solid {ACCENT}55;border-radius:12px;")
        blay = QVBoxLayout(banner)
        blay.addWidget(label("Best Overall", size=11, color=MUTED))
        blay.addWidget(label(best, size=20, bold=True, color=ACCENT))
        self._layout.insertWidget(0, banner)

        # Recommendation
        rec_box = QFrame()
        rec_box.setStyleSheet(f"background:{CARD_BG};border:1px solid {BORDER};border-radius:12px;")
        rlay = QVBoxLayout(rec_box)
        rlay.addWidget(label("Recommendation", size=11, bold=True, color=MUTED))
        rlay.addWidget(label(rec, size=12, color=TEXT))
        self._layout.insertWidget(1, rec_box)

        # Insights
        insights = data.get("insights", [])
        if insights:
            ins_box = QFrame()
            ins_box.setStyleSheet(f"background:{CARD_BG};border:1px solid {BORDER};border-radius:12px;")
            ilay = QVBoxLayout(ins_box)
            ilay.addWidget(label("Insights", size=13, bold=True))
            for insight in insights:
                row = QHBoxLayout()
                dot = label("•", size=14, color=ACCENT)
                dot.setFixedWidth(14)
                row.addWidget(dot)
                row.addWidget(label(insight, size=11, color=MUTED))
                ilay.addLayout(row)
            self._layout.insertWidget(2, ins_box)


class ChartsTab(QScrollArea):
    def __init__(self, parent=None):
        super().__init__(parent)
        self.setWidgetResizable(True)
        self.setStyleSheet(f"background:{DARK_BG};border:none;")
        self._container = QWidget()
        self._container.setStyleSheet(f"background:{DARK_BG};")
        self._layout = QVBoxLayout(self._container)
        self._layout.setSpacing(16)
        self._layout.setContentsMargins(16, 16, 16, 16)
        self._layout.addStretch()
        self.setWidget(self._container)

    def load(self, data: dict):
        while self._layout.count() > 1:
            item = self._layout.takeAt(0)
            if item.widget():
                item.widget().deleteLater()

        charts = data.get("charts", [])
        for i, c in enumerate(charts):
            entries = c.get("data", [])
            labels = [e["label"].replace("_", " ") for e in entries]
            values = [float(e["value"]) for e in entries]
            canvas = ChartCanvas(
                title=c.get("title", ""),
                labels=labels,
                values=values,
                unit=c.get("unit", ""),
                higher_is_better=c.get("higherIsBetter", True)
            )
            self._layout.insertWidget(i, canvas)


class ModelScoresTab(QScrollArea):
    def __init__(self, parent=None):
        super().__init__(parent)
        self.setWidgetResizable(True)
        self.setStyleSheet(f"background:{DARK_BG};border:none;")
        self._container = QWidget()
        self._container.setStyleSheet(f"background:{DARK_BG};")
        self._layout = QVBoxLayout(self._container)
        self._layout.setSpacing(12)
        self._layout.setContentsMargins(16, 16, 16, 16)
        self._layout.addStretch()
        self.setWidget(self._container)

    def load(self, data: dict):
        while self._layout.count() > 1:
            item = self._layout.takeAt(0)
            if item.widget():
                item.widget().deleteLater()

        models = data.get("models", [])
        for i, m in enumerate(models):
            box = QFrame()
            box.setStyleSheet(f"background:{CARD_BG};border:1px solid {BORDER};border-radius:12px;")
            blay = QVBoxLayout(box)

            name_row = QHBoxLayout()
            name_row.addWidget(label(m["name"].replace("_", " "), size=14, bold=True))
            name_row.addStretch()
            qs = m.get("qualityScore", 0)
            q_color = GREEN if qs >= 70 else (ACCENT if qs >= 50 else ORANGE)
            name_row.addWidget(label(f"Quality {qs:.0f}", size=12, bold=True, color=q_color))
            blay.addLayout(name_row)

            grid = QGridLayout()
            grid.setSpacing(6)
            metrics = [
                ("Avg TPS", f"{m.get('avgTps', 0):.1f}"),
                ("TTFT", f"{m.get('avgTtftMs', 0):.0f} ms"),
                ("RAM", f"{m.get('avgRamMb', 0):.0f} MB"),
                ("Tokens", f"{m.get('totalTokens', 0)}"),
                ("Coherence", f"{m.get('chainCoherenceScore', 0):.0f}"),
                ("Accuracy", f"{m.get('accuracyScore', 0):.0f}"),
            ]
            for j, (k, v) in enumerate(metrics):
                grid.addWidget(label(k, size=10, color=MUTED), j // 3, (j % 3) * 2)
                grid.addWidget(label(v, size=11, bold=True), j // 3, (j % 3) * 2 + 1)
            blay.addLayout(grid)

            strengths = m.get("strengths", [])
            weaknesses = m.get("weaknesses", [])
            if strengths:
                blay.addWidget(label("Strengths: " + ", ".join(strengths), size=10, color=GREEN))
            if weaknesses:
                blay.addWidget(label("Weaknesses: " + ", ".join(weaknesses), size=10, color=ORANGE))

            self._layout.insertWidget(i, box)


class PerformanceTab(QScrollArea):
    def __init__(self, parent=None):
        super().__init__(parent)
        self.setWidgetResizable(True)
        self.setStyleSheet(f"background:{DARK_BG};border:none;")
        self._container = QWidget()
        self._container.setStyleSheet(f"background:{DARK_BG};")
        self._layout = QVBoxLayout(self._container)
        self._layout.setSpacing(16)
        self._layout.setContentsMargins(16, 16, 16, 16)
        self._layout.addStretch()
        self.setWidget(self._container)

    def load(self, data: dict):
        while self._layout.count() > 1:
            item = self._layout.takeAt(0)
            if item.widget():
                item.widget().deleteLater()

        models = data.get("models", [])
        if not models:
            return

        names = [m["name"].replace("_", " ") for m in models]

        perf_metrics = [
            ("Tokens / sec (TPS)", [m.get("avgTps", 0) for m in models], "", True),
            ("Time to First Token (ms)", [m.get("avgTtftMs", 0) for m in models], "ms", False),
            ("RAM Usage (MB)", [m.get("avgRamMb", 0) for m in models], "MB", False),
        ]

        for i, (title, values, unit, higher) in enumerate(perf_metrics):
            canvas = ChartCanvas(title, names, values, unit, higher)
            self._layout.insertWidget(i, canvas)


class DialoguesTab(QWidget):
    def __init__(self, parent=None):
        super().__init__(parent)
        self.setStyleSheet(f"background:{DARK_BG};")
        self._data: dict[str, list] = {}

        layout = QVBoxLayout(self)
        layout.setSpacing(10)
        layout.setContentsMargins(16, 16, 16, 16)

        top = QHBoxLayout()
        top.addWidget(label("Model", size=12, color=MUTED))
        self._model_combo = QComboBox()
        self._model_combo.setStyleSheet(
            f"background:{CARD_BG};color:{TEXT};border:1px solid {BORDER};border-radius:8px;padding:4px 8px;"
        )
        self._model_combo.currentTextChanged.connect(self._show_model)
        top.addWidget(self._model_combo)
        top.addStretch()
        layout.addLayout(top)

        self._scroll = QScrollArea()
        self._scroll.setWidgetResizable(True)
        self._scroll.setStyleSheet(f"background:{DARK_BG};border:none;")
        self._inner = QWidget()
        self._inner.setStyleSheet(f"background:{DARK_BG};")
        self._inner_layout = QVBoxLayout(self._inner)
        self._inner_layout.setSpacing(12)
        self._inner_layout.setContentsMargins(0, 0, 0, 0)
        self._inner_layout.addStretch()
        self._scroll.setWidget(self._inner)
        layout.addWidget(self._scroll)

    def load_models(self, names: list):
        self._model_combo.clear()
        self._model_combo.addItems(names)

    def load_prompts(self, model_name: str, results: list):
        self._data[model_name] = results
        if self._model_combo.currentText() == model_name:
            self._show_model(model_name)

    def _show_model(self, model_name: str):
        while self._inner_layout.count() > 1:
            item = self._inner_layout.takeAt(0)
            if item.widget():
                item.widget().deleteLater()

        results = self._data.get(model_name, [])
        for i, r in enumerate(results):
            box = QFrame()
            box.setStyleSheet(
                f"background:{CARD_BG};border:1px solid {BORDER};border-radius:10px;"
            )
            blay = QVBoxLayout(box)

            # Header row
            header = QHBoxLayout()
            ds = r.get("dataset", "") + " / " + r.get("subcategory", "")
            header.addWidget(label(ds, size=10, bold=True, color=ACCENT))
            header.addStretch()
            bench = r.get("benchmark", {})
            tps = bench.get("tps", 0)
            header.addWidget(label(f"TPS {tps:.1f}", size=10, color=MUTED))
            blay.addLayout(header)

            blay.addWidget(label("Prompt", size=10, color=MUTED))
            prompt_text = QTextEdit(r.get("prompt", ""))
            prompt_text.setReadOnly(True)
            prompt_text.setFixedHeight(60)
            prompt_text.setStyleSheet(
                f"background:#0d1117;color:{TEXT};border:1px solid {BORDER};border-radius:6px;font-size:11px;"
            )
            blay.addWidget(prompt_text)

            blay.addWidget(label("Response", size=10, color=MUTED))
            out_text = QTextEdit(r.get("output", ""))
            out_text.setReadOnly(True)
            out_text.setFixedHeight(90)
            out_text.setStyleSheet(
                f"background:#0d1117;color:{TEXT};border:1px solid {BORDER};border-radius:6px;font-size:11px;"
            )
            blay.addWidget(out_text)

            if r.get("expected") and r.get("codeCorrect") is not None:
                correct = r["codeCorrect"]
                color = GREEN if correct else ORANGE
                blay.addWidget(label(
                    f"Expected: {r['expected']}  |  {'Correct' if correct else 'Incorrect'}",
                    size=10, color=color
                ))

            self._inner_layout.insertWidget(i, box)


# ── Main window ───────────────────────────────────────────────────────────────

class MainWindow(QMainWindow):
    def __init__(self):
        super().__init__()
        self.setWindowTitle("CAP-LLMs Dashboard")
        self.resize(1100, 750)
        self._base_url = ""
        self._workers: list[QThread] = []

        self.setStyleSheet(f"""
            QMainWindow, QWidget {{ background: {DARK_BG}; color: {TEXT}; }}
            QTabWidget::pane {{ border: 1px solid {BORDER}; border-radius: 8px; }}
            QTabBar::tab {{
                background: {CARD_BG}; color: {MUTED}; padding: 8px 18px;
                border-top-left-radius: 6px; border-top-right-radius: 6px;
                margin-right: 2px;
            }}
            QTabBar::tab:selected {{ background: {ACCENT}22; color: {ACCENT}; font-weight: bold; }}
            QScrollBar:vertical {{ background: {DARK_BG}; width: 6px; }}
            QScrollBar::handle:vertical {{ background: {BORDER}; border-radius: 3px; }}
            QScrollBar::add-line:vertical, QScrollBar::sub-line:vertical {{ height: 0; }}
        """)

        central = QWidget()
        self.setCentralWidget(central)
        root = QVBoxLayout(central)
        root.setSpacing(0)
        root.setContentsMargins(0, 0, 0, 0)

        # ── Connection bar
        conn_bar = QFrame()
        conn_bar.setStyleSheet(f"background:{CARD_BG};border-bottom:1px solid {BORDER};")
        conn_lay = QHBoxLayout(conn_bar)
        conn_lay.setContentsMargins(16, 10, 16, 10)
        conn_lay.setSpacing(10)

        conn_lay.addWidget(label("Phone IP:Port", size=11, color=MUTED))
        self._ip_edit = QLineEdit(f"192.168.1.100:{DEFAULT_PORT}")
        self._ip_edit.setFixedWidth(220)
        self._ip_edit.setStyleSheet(
            f"background:#0d1117;color:{TEXT};border:1px solid {BORDER};"
            f"border-radius:8px;padding:6px 10px;font-size:12px;"
        )
        conn_lay.addWidget(self._ip_edit)

        self._connect_btn = QPushButton("Connect")
        self._connect_btn.setFixedWidth(90)
        self._connect_btn.setStyleSheet(
            f"background:{ACCENT};color:#fff;border:none;border-radius:8px;"
            f"padding:7px 0;font-size:13px;font-weight:bold;"
        )
        self._connect_btn.clicked.connect(self._connect)
        conn_lay.addWidget(self._connect_btn)

        self._status_label = label("Not connected", size=11, color=MUTED)
        conn_lay.addWidget(self._status_label)
        conn_lay.addStretch()

        self._refresh_btn = QPushButton("Refresh")
        self._refresh_btn.setFixedWidth(80)
        self._refresh_btn.setEnabled(False)
        self._refresh_btn.setStyleSheet(
            f"background:{BORDER};color:{TEXT};border:none;border-radius:8px;"
            f"padding:7px 0;font-size:12px;"
        )
        self._refresh_btn.clicked.connect(self._fetch_all)
        conn_lay.addWidget(self._refresh_btn)

        root.addWidget(conn_bar)

        # ── Tabs
        self._tabs = QTabWidget()
        self._overview_tab = OverviewTab()
        self._charts_tab = ChartsTab()
        self._scores_tab = ModelScoresTab()
        self._perf_tab = PerformanceTab()
        self._dialogues_tab = DialoguesTab()

        self._tabs.addTab(self._overview_tab, "Overview")
        self._tabs.addTab(self._charts_tab, "Charts")
        self._tabs.addTab(self._scores_tab, "Model Scores")
        self._tabs.addTab(self._perf_tab, "Performance")
        self._tabs.addTab(self._dialogues_tab, "Dialogues")

        root.addWidget(self._tabs)

    def _connect(self):
        raw = self._ip_edit.text().strip()
        if ":" not in raw:
            raw = f"{raw}:{DEFAULT_PORT}"
        self._base_url = f"http://{raw}"
        self._status_label.setText("Connecting…")
        self._status_label.setStyleSheet(f"color:{MUTED};background:transparent;border:none;")
        self._fetch_all()

    def _fetch_all(self):
        self._fetch("/api/analysis")
        self._fetch("/api/models")

    def _fetch(self, endpoint: str):
        w = FetchWorker(self._base_url, endpoint)
        w.done.connect(self._on_done)
        w.error.connect(self._on_error)
        w.finished.connect(lambda: self._workers.remove(w) if w in self._workers else None)
        self._workers.append(w)
        w.start()

    def _on_done(self, result: dict):
        endpoint = result["endpoint"]
        data = result["data"]

        if endpoint == "/api/analysis":
            self._overview_tab.load(data)
            self._charts_tab.load(data)
            self._scores_tab.load(data)
            self._perf_tab.load(data)
            self._status_label.setText("Connected  ✓")
            self._status_label.setStyleSheet(f"color:{GREEN};background:transparent;border:none;")
            self._refresh_btn.setEnabled(True)

        elif endpoint == "/api/models":
            names: list = data if isinstance(data, list) else []
            self._dialogues_tab.load_models(names)
            for name in names:
                self._fetch(f"/api/prompts/{name}")

        elif endpoint.startswith("/api/prompts/"):
            model_name = endpoint.removeprefix("/api/prompts/")
            results: list = data if isinstance(data, list) else []
            self._dialogues_tab.load_prompts(model_name, results)

    def _on_error(self, msg: str):
        self._status_label.setText(f"Error: {msg}")
        self._status_label.setStyleSheet(f"color:{ORANGE};background:transparent;border:none;")

    def closeEvent(self, event):
        for w in self._workers:
            w.quit()
        super().closeEvent(event)


# ── Entry point ───────────────────────────────────────────────────────────────

if __name__ == "__main__":
    app = QApplication(sys.argv)
    app.setFont(QFont("Segoe UI", 11))
    win = MainWindow()
    win.show()
    sys.exit(app.exec())
