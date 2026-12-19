"""
Alpha for Windows Desktop
A pitch-black & cyan personal AI character that stays on standby and pops up
when you say "Alpha", ignores all other speech, opens Windows apps, sets
timers/reminders, checks system status, and speaks replies offline.
"""

from __future__ import annotations

import datetime
import math
import os
import queue
import re
import subprocess
import threading
import time
import tkinter as tk
from pathlib import Path
from typing import Callable

try:
    import psutil
except ImportError:
    psutil = None

try:
    import pyttsx3
except ImportError:
    pyttsx3 = None

try:
    import speech_recognition as sr
except ImportError:
    sr = None


ALPHA_WAKE_REGEX = re.compile(r"\balpha\b", re.IGNORECASE)

BG_BLACK = "#000000"
BG_CARD = "#0D0D0D"
BG_INPUT = "#161616"
BORDER_SUBTLE = "#262626"
TEXT_PRIMARY = "#FFFFFF"
TEXT_MUTED = "#A3A3A3"
ACCENT_CYAN = "#00E5FF"
ACCENT_MINT = "#00E676"


class WindowsActionEngine:
    """Offline-first command handler for Windows 10/11."""

    COMMON_COMMANDS: dict[str, str] = {
        "notepad": "notepad.exe",
        "calculator": "calc.exe",
        "calc": "calc.exe",
        "paint": "mspaint.exe",
        "cmd": "cmd.exe",
        "command prompt": "cmd.exe",
        "terminal": "wt.exe",
        "powershell": "powershell.exe",
        "explorer": "explorer.exe",
        "files": "explorer.exe",
        "file explorer": "explorer.exe",
        "task manager": "taskmgr.exe",
        "settings": "ms-settings:",
        "wifi": "ms-settings:network-wifi",
        "bluetooth": "ms-settings:bluetooth",
        "chrome": "chrome",
        "edge": "msedge",
        "browser": "msedge",
    }

    def __init__(self, on_reminder_fire: Callable[[str], None]) -> None:
        self.on_reminder_fire = on_reminder_fire
        self._shortcut_cache: dict[str, Path] = {}
        self._refresh_start_menu_shortcuts()

    def _refresh_start_menu_shortcuts(self) -> None:
        roots = [
            Path(os.environ.get("APPDATA", "")) / "Microsoft/Windows/Start Menu/Programs",
            Path(os.environ.get("PROGRAMDATA", "")) / "Microsoft/Windows/Start Menu/Programs",
        ]
        found: dict[str, Path] = {}
        for root in roots:
            if not root.exists():
                continue
            for lnk in root.rglob("*.lnk"):
                name = lnk.stem.lower().strip()
                if name and name not in found:
                    found[name] = lnk
        self._shortcut_cache = found

    def handle(self, raw_text: str) -> str:
        text = raw_text.strip()
        lower = text.lower()
        if not text:
            return "Yes? I'm listening."

        if lower in {"hi", "hello", "hey", "help"}:
            return "Hi, I'm Alpha on Windows. Ask me to open an app, set a timer or reminder, or check battery and time."

        # Time & Date
        if any(p in lower for p in ("what time", "current time", "time now", "date", "today")) or lower == "time":
            now = datetime.datetime.now().strftime("%A, %b %d • %I:%M %p")
            return f"It's {now}."

        # Battery / System
        if "battery" in lower or "power" in lower:
            if psutil is not None and hasattr(psutil, "sensors_battery"):
                bat = psutil.sensors_battery()
                if bat is not None:
                    plug = " (plugged in)" if bat.power_plugged else ""
                    return f"Battery is at {round(bat.percent)}%{plug}."
            return "Battery info unavailable on this desktop."

        # Quick timer
        timer_match = re.search(r"timer.*?(\d+)\s*(sec|second|seconds|min|minute|minutes)", lower)
        if "timer" in lower and timer_match:
            amount = int(timer_match.group(1))
            unit = timer_match.group(2)
            seconds = amount if unit.startswith("sec") else amount * 60
            threading.Timer(seconds, lambda: self.on_reminder_fire(f"{amount} {unit} timer finished!")).start()
            return f"Started a {amount} {unit} timer."

        # Quick reminder
        rem_match = re.search(r"(?:remind me(?: to)?)\s+(.+?)\s+in\s+(\d+)\s*(sec|second|seconds|min|minute|minutes)", lower)
        if rem_match:
            task = rem_match.group(1).strip()
            amount = int(rem_match.group(2))
            unit = rem_match.group(3)
            seconds = amount if unit.startswith("sec") else amount * 60
            threading.Timer(seconds, lambda: self.on_reminder_fire(f"Reminder: {task}")).start()
            return f"Okay, I'll remind you to {task} in {amount} {unit}."

        # Open Windows app
        open_match = re.match(r"^(?:please\s+)?(?:open|launch|start)\s+(?:the\s+)?(.+?)(?:\s+app)?[.!?]*$", lower)
        if open_match:
            target = open_match.group(1).strip()
            return self._open_app(target)

        # Simple math
        math_expr = lower.replace("what is", "").replace("calculate", "").strip()
        if re.fullmatch(r"[0-9.+\-*/()\s]+", math_expr) and any(op in math_expr for op in "+-*/"):
            try:
                value = eval(math_expr, {"__builtins__": {}}, {})
                return f"{math_expr} = {value}"
            except Exception:
                pass

        return f"I heard \"{text}\". Right now on Windows I can open apps, set timers/reminders, and check time or battery."

    def _open_app(self, target: str) -> str:
        # 1. Known system/app commands
        for key, cmd in self.COMMON_COMMANDS.items():
            if target == key or key in target:
                try:
                    if cmd.startswith("ms-settings:"):
                        os.startfile(cmd)
                    else:
                        subprocess.Popen(["cmd", "/c", "start", "", cmd], shell=False)
                    return f"Opening {key.title()}."
                except Exception as exc:
                    return f"Couldn't launch {target}: {exc}"

        # 2. Start Menu shortcuts
        if not self._shortcut_cache:
            self._refresh_start_menu_shortcuts()
        for name, path in self._shortcut_cache.items():
            if target == name or target in name:
                try:
                    os.startfile(str(path))
                    return f"Opening {path.stem}."
                except Exception as exc:
                    return f"Found {path.stem}, but failed to open it: {exc}"

        return f"Couldn't find an installed app matching \"{target}\"."


class AlphaDesktopCharacterApp:
    """Animated pitch-black & cyan Alpha character popup for Windows."""

    def __init__(self) -> None:
        self.root = tk.Tk()
        self.root.title("Alpha")
        self.root.configure(bg=BG_BLACK)
        self.root.attributes("-topmost", True)
        self.root.overrideredirect(True)

        self.ui_queue: queue.Queue[tuple[str, str]] = queue.Queue()
        self.expanded = True
        self.phase = 0.0
        self.visual_state = "IDLE"  # IDLE, LISTENING, SPEAKING
        self.awaiting_follow_up = False
        self.listening_active = True
        self.engine = WindowsActionEngine(on_reminder_fire=self._on_reminder_from_thread)
        self.tts_lock = threading.Lock()
        self._tts = self._init_tts()

        self._drag_x = 0
        self._drag_y = 0

        self._build_ui()
        self._position_bottom_right()
        self._start_voice_thread()
        self._animate_character()
        self._poll_queue()

    def _init_tts(self):
        if pyttsx3 is None:
            return None
        try:
            engine = pyttsx3.init()
            engine.setProperty("rate", 178)
            return engine
        except Exception:
            return None

    def _speak(self, message: str) -> None:
        self.ui_queue.put(("STATE", "SPEAKING"))

        def worker() -> None:
            if self._tts is not None:
                with self.tts_lock:
                    try:
                        self._tts.say(message)
                        self._tts.runAndWait()
                    except Exception:
                        pass
            self.ui_queue.put(("STATE", "IDLE"))

        threading.Thread(target=worker, daemon=True).start()

    def _build_ui(self) -> None:
        self.card = tk.Frame(
            self.root,
            bg=BG_CARD,
            highlightbackground=BORDER_SUBTLE,
            highlightthickness=1,
            padx=14,
            pady=12,
        )
        self.card.pack(fill=tk.BOTH, expand=True)

        # Header row (draggable)
        header = tk.Frame(self.card, bg=BG_CARD)
        header.pack(fill=tk.X)
        header.bind("<ButtonPress-1>", self._start_drag)
        header.bind("<B1-Motion>", self._on_drag)

        title = tk.Label(
            header,
            text="ALPHA",
            fg=TEXT_PRIMARY,
            bg=BG_CARD,
            font=("Segoe UI", 11, "bold"),
        )
        title.pack(side=tk.LEFT)
        title.bind("<ButtonPress-1>", self._start_drag)
        title.bind("<B1-Motion>", self._on_drag)

        self.status_badge = tk.Label(
            header,
            text="● Wake Ready",
            fg=ACCENT_MINT,
            bg=BG_CARD,
            font=("Segoe UI", 9),
        )
        self.status_badge.pack(side=tk.LEFT, padx=(8, 0))

        close_btn = tk.Button(
            header,
            text="✕",
            command=self._quit_app,
            bg=BG_CARD,
            fg=TEXT_MUTED,
            activebackground=BG_INPUT,
            activeforeground=TEXT_PRIMARY,
            bd=0,
            font=("Segoe UI", 10),
            cursor="hand2",
        )
        close_btn.pack(side=tk.RIGHT)

        min_btn = tk.Button(
            header,
            text="—",
            command=self._collapse_to_badge,
            bg=BG_CARD,
            fg=TEXT_MUTED,
            activebackground=BG_INPUT,
            activeforeground=TEXT_PRIMARY,
            bd=0,
            font=("Segoe UI", 10),
            cursor="hand2",
            padx=6,
        )
        min_btn.pack(side=tk.RIGHT)

        # Animated Alpha Character Canvas + Reply Text
        body = tk.Frame(self.card, bg=BG_CARD)
        body.pack(fill=tk.BOTH, expand=True, pady=(10, 8))

        self.canvas = tk.Canvas(
            body,
            width=84,
            height=84,
            bg=BG_CARD,
            highlightthickness=0,
        )
        self.canvas.pack(side=tk.LEFT, padx=(0, 12))

        self.reply_var = tk.StringVar(
            value='Say "Alpha" anytime to summon me on your Windows desktop.'
        )
        self.reply_label = tk.Label(
            body,
            textvariable=self.reply_var,
            fg=TEXT_PRIMARY,
            bg=BG_CARD,
            justify=tk.LEFT,
            wraplength=220,
            font=("Segoe UI", 10),
        )
        self.reply_label.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)

        # Bottom Command Bar
        footer = tk.Frame(self.card, bg=BG_CARD)
        footer.pack(fill=tk.X)

        self.entry = tk.Entry(
            footer,
            bg=BG_INPUT,
            fg=TEXT_PRIMARY,
            insertbackground=ACCENT_CYAN,
            relief=tk.FLAT,
            font=("Segoe UI", 10),
        )
        self.entry.pack(side=tk.LEFT, fill=tk.X, expand=True, ipady=6, padx=(0, 8))
        self.entry.bind("<Return>", lambda _e: self._submit_text())

        send_btn = tk.Button(
            footer,
            text="Ask",
            command=self._submit_text,
            bg=ACCENT_CYAN,
            fg=BG_BLACK,
            activebackground="#4CEEFF",
            activeforeground=BG_BLACK,
            bd=0,
            padx=12,
            pady=5,
            font=("Segoe UI", 9, "bold"),
            cursor="hand2",
        )
        send_btn.pack(side=tk.RIGHT)

        # Mini collapsed corner badge (hidden until collapsed)
        self.mini_badge = tk.Canvas(
            self.root,
            width=58,
            height=58,
            bg=BG_BLACK,
            highlightbackground=ACCENT_CYAN,
            highlightthickness=1,
            cursor="hand2",
        )
        self.mini_badge.create_oval(7, 7, 51, 51, fill=BG_CARD, outline=ACCENT_CYAN, width=2)
        self.mini_badge.create_text(29, 29, text="α", fill=ACCENT_CYAN, font=("Segoe UI", 20, "bold"))
        self.mini_badge.bind("<Button-1>", lambda _e: self._expand_character())

    def _position_bottom_right(self) -> None:
        self.root.update_idletasks()
        w, h = (356, 206) if self.expanded else (58, 58)
        sw = self.root.winfo_screenwidth()
        sh = self.root.winfo_screenheight()
        x = sw - w - 24
        y = sh - h - 64
        self.root.geometry(f"{w}x{h}+{x}+{y}")

    def _start_drag(self, event: tk.Event) -> None:
        self._drag_x = event.x
        self._drag_y = event.y

    def _on_drag(self, event: tk.Event) -> None:
        x = self.root.winfo_x() + event.x - self._drag_x
        y = self.root.winfo_y() + event.y - self._drag_y
        self.root.geometry(f"+{x}+{y}")

    def _collapse_to_badge(self) -> None:
        if not self.expanded:
            return
        self.expanded = False
        self.card.pack_forget()
        self.mini_badge.pack(fill=tk.BOTH, expand=True)
        self._position_bottom_right()

    def _expand_character(self) -> None:
        if not self.expanded:
            self.expanded = True
            self.mini_badge.pack_forget()
            self.card.pack(fill=tk.BOTH, expand=True)
            self._position_bottom_right()
        self.root.deiconify()
        self.root.lift()
        self.root.attributes("-topmost", True)

    def _animate_character(self) -> None:
        self.phase += 0.12
        self.canvas.delete("all")
        cx, cy = 42, 42

        pulse = math.sin(self.phase) * 3.0
        ring_color = ACCENT_CYAN if self.visual_state != "LISTENING" else ACCENT_MINT

        # Outer pulse ring
        r_outer = 34 + (pulse if self.visual_state != "IDLE" else pulse * 0.4)
        self.canvas.create_oval(
            cx - r_outer, cy - r_outer, cx + r_outer, cy + r_outer,
            outline=ring_color,
            width=2 if self.visual_state != "IDLE" else 1,
        )

        # Character head/core circle
        self.canvas.create_oval(
            cx - 26, cy - 26, cx + 26, cy + 26,
            fill=BG_BLACK,
            outline=ACCENT_CYAN,
            width=2,
        )

        # Animated A / α character emblem with subtle breathing/blink
        blink = abs(math.sin(self.phase * 0.35)) < 0.06
        eye_h = 1 if blink else 4
        self.canvas.create_oval(cx - 10, cy - 6 - eye_h, cx - 5, cy - 6 + eye_h, fill=ACCENT_CYAN, outline="")
        self.canvas.create_oval(cx + 5, cy - 6 - eye_h, cx + 10, cy - 6 + eye_h, fill=ACCENT_CYAN, outline="")

        # Alpha wave mouth when speaking/listening, calm smile when idle
        if self.visual_state == "SPEAKING":
            amp = 3 + abs(math.sin(self.phase * 2.4)) * 5
            self.canvas.create_arc(
                cx - 10, cy + 2 - amp, cx + 10, cy + 6 + amp,
                start=180, extent=180, style=tk.CHORD, fill=ACCENT_CYAN, outline=ACCENT_CYAN
            )
        else:
            self.canvas.create_arc(
                cx - 9, cy + 2, cx + 9, cy + 12,
                start=200, extent=140, style=tk.ARC, outline=TEXT_PRIMARY, width=2
            )

        self.root.after(45, self._animate_character)

    def _submit_text(self) -> None:
        text = self.entry.get().strip()
        if not text:
            return
        self.entry.delete(0, tk.END)
        self._process_command(text)

    def _process_command(self, command: str) -> None:
        self._expand_character()
        reply = self.engine.handle(command)
        self.reply_var.set(reply)
        self._speak(reply)

    def _on_reminder_from_thread(self, msg: str) -> None:
        self.ui_queue.put(("REMINDER", msg))

    def _start_voice_thread(self) -> None:
        if sr is None:
            self.status_badge.configure(text="● Text Mode (install SpeechRecognition)", fg=TEXT_MUTED)
            return

        def listen_loop() -> None:
            recognizer = sr.Recognizer()
            recognizer.energy_threshold = 300
            recognizer.dynamic_energy_threshold = True

            try:
                mic = sr.Microphone()
            except Exception:
                self.ui_queue.put(("MIC_ERR", "No microphone detected"))
                return

            with mic as source:
                recognizer.adjust_for_ambient_noise(source, duration=0.8)

            while self.listening_active:
                try:
                    with mic as source:
                        audio = recognizer.listen(source, timeout=4, phrase_time_limit=6)
                    transcript = recognizer.recognize_google(audio).strip()
                    if transcript:
                        self.ui_queue.put(("VOICE", transcript))
                except Exception:
                    time.sleep(0.2)

        threading.Thread(target=listen_loop, daemon=True).start()

    def _handle_voice_transcript(self, transcript: str) -> None:
        has_alpha = bool(ALPHA_WAKE_REGEX.search(transcript))
        if not has_alpha and not self.awaiting_follow_up:
            # Silently ignore speech that does not call "Alpha"
            return

        if has_alpha:
            match = ALPHA_WAKE_REGEX.search(transcript)
            assert match is not None
            command = transcript[match.end():].strip(" ,.:!?")
        else:
            command = transcript.strip()

        self.awaiting_follow_up = False
        self._expand_character()

        if not command:
            self.awaiting_follow_up = True
            self.visual_state = "LISTENING"
            self.status_badge.configure(text="● Listening…", fg=ACCENT_CYAN)
            self.reply_var.set("Yes? I'm listening…")
            self._speak("Yes, I'm listening.")
            return

        self._process_command(command)

    def _poll_queue(self) -> None:
        while not self.ui_queue.empty():
            kind, payload = self.ui_queue.get_nowait()
            if kind == "VOICE":
                self._handle_voice_transcript(payload)
            elif kind == "STATE":
                self.visual_state = payload
                if payload == "IDLE":
                    self.status_badge.configure(text="● Wake Ready", fg=ACCENT_MINT)
                elif payload == "SPEAKING":
                    self.status_badge.configure(text="● Replying", fg=ACCENT_CYAN)
            elif kind == "REMINDER":
                self._expand_character()
                self.reply_var.set(payload)
                self._speak(payload)
            elif kind == "MIC_ERR":
                self.status_badge.configure(text=f"● {payload}", fg=TEXT_MUTED)

        self.root.after(80, self._poll_queue)

    def _quit_app(self) -> None:
        self.listening_active = False
        self.root.destroy()

    def run(self) -> None:
        self.root.mainloop()


if __name__ == "__main__":
    AlphaDesktopCharacterApp().run()
