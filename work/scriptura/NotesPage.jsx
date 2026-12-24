import { useState, useEffect, useMemo, useRef } from "react";
import { ChevronLeft, StickyNote, Plus, Search, Trash2, Check, X, Pencil } from "lucide-react";
import { cn } from "@/lib/utils";
import { useFitHeight } from "@/lib/use-fit-height";

/* My Notes — a standalone notes page opened from Home → Quick Access → Notes.
 * Free-standing notes (create, rename, edit, save, delete) stored in
 * localStorage, so the page works fully offline. Distinct from verse notes
 * (bible_verse_notes_v2 in AppContext), which stay attached to verses. */

const STORAGE_KEY = "scriptura_my_notes_v1";

function loadNotes() {
  try {
    const arr = JSON.parse(localStorage.getItem(STORAGE_KEY));
    return Array.isArray(arr) ? arr : [];
  } catch {
    return [];
  }
}

function saveNotes(arr) {
  try { localStorage.setItem(STORAGE_KEY, JSON.stringify(arr)); } catch { /* storage full/private mode */ }
}

function loadVerseNotes() {
  // verse notes (attached to Bible verses, written from the reader) — shown
  // read-only under My Notes so they stay reachable after the inline list moved here
  try {
    const obj = JSON.parse(localStorage.getItem("bible_verse_notes_v2"));
    return obj && typeof obj === "object" ? Object.entries(obj) : [];
  } catch {
    return [];
  }
}

const fmtDate = (ts) => {
  try {
    return new Date(ts).toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" });
  } catch {
    return "";
  }
};

export default function NotesPage({ onBack, language = "en" }) {
  const isNe = language === "ne";
  const fitRef = useRef(null);
  useFitHeight(fitRef, "notes");
  const [notes, setNotes] = useState(loadNotes);
  const [editingId, setEditingId] = useState(null); // null = list view
  const [draft, setDraft] = useState({ title: "", body: "" });
  const [query, setQuery] = useState("");
  const [confirmId, setConfirmId] = useState(null); // delete confirmation
  const [savedFlash, setSavedFlash] = useState(false);
  const titleRef = useRef(null);
  // verse notes refresh when the page mounts / returns from the reader
  const [verseNotes, setVerseNotes] = useState(loadVerseNotes);
  useEffect(() => { setVerseNotes(loadVerseNotes()); }, [editingId]);

  useEffect(() => { saveNotes(notes); }, [notes]);

  // editor opened with an existing note → focus the title for instant rename
  useEffect(() => {
    if (editingId && titleRef.current) {
      const t = setTimeout(() => titleRef.current?.focus(), 60);
      return () => clearTimeout(t);
    }
  }, [editingId]);

  const sorted = useMemo(
    () => [...notes].sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0)),
    [notes]
  );
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return sorted;
    return sorted.filter((n) =>
      (n.title || "").toLowerCase().includes(q) || (n.body || "").toLowerCase().includes(q)
    );
  }, [sorted, query]);

  const openEditor = (note) => {
    setConfirmId(null);
    setDraft({
      title: note?.title || "",
      body: note?.body || "",
    });
    setEditingId(note?.id || "new");
  };

  const closeEditor = () => {
    setEditingId(null);
    setSavedFlash(false);
  };

  const save = () => {
    const now = Date.now();
    const title = draft.title.trim() || (isNe ? "शीर्षक नभएको नोट" : "Untitled note");
    if (editingId === "new") {
      const note = { id: `n${now}`, title, body: draft.body, createdAt: now, updatedAt: now };
      setNotes((prev) => [note, ...prev]);
      setEditingId(note.id); // stay in the editor on the saved note
    } else {
      setNotes((prev) =>
        prev.map((n) => (n.id === editingId ? { ...n, title, body: draft.body, updatedAt: now } : n))
      );
    }
    setSavedFlash(true);
    setTimeout(() => setSavedFlash(false), 1400);
  };

  const remove = (id) => {
    setNotes((prev) => prev.filter((n) => n.id !== id));
    setConfirmId(null);
    if (editingId === id) closeEditor();
  };

  /* ── editor view ── */
  if (editingId) {
    const isNew = editingId === "new";
    return (
      <div ref={fitRef} className="fit-h max-w-2xl mx-auto flex flex-col overflow-hidden bg-background">
        {/* header — back · title · save */}
        <div className="flex items-center gap-2 px-3 py-2.5 border-b border-border/40 shrink-0 bg-background/95">
          <button onClick={closeEditor} className="p-2 -ml-1 rounded-lg hover:bg-muted text-muted-foreground" aria-label={isNe ? "पछाडि" : "Back"}>
            <ChevronLeft className="w-6 h-6" />
          </button>
          <h2 className="flex-1 text-[16px] font-heading font-bold text-center truncate">
            {isNew ? (isNe ? "नयाँ नोट" : "New note") : (isNe ? "नोट सम्पादन" : "Edit note")}
          </h2>
          <button
            onClick={save}
            className={cn(
              "flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-[13px] font-body font-semibold transition-colors",
              savedFlash ? "bg-green-600 text-white" : "bg-green-500/15 text-green-700 hover:bg-green-500/25 active:bg-green-500/30"
            )}
          >
            {savedFlash ? <Check className="w-4 h-4" /> : <Check className="w-4 h-4 opacity-70" />}
            {savedFlash ? (isNe ? "सुरक्षित" : "Saved") : (isNe ? "सुरक्षित गर्नुहोस्" : "Save")}
          </button>
        </div>

        <div className="flex-1 min-h-0 overflow-y-auto nice-scroll px-4 py-3">
          {/* title — rename in place */}
          <input
            ref={titleRef}
            value={draft.title}
            onChange={(e) => setDraft((d) => ({ ...d, title: e.target.value }))}
            placeholder={isNe ? "नोटको शीर्षक" : "Note title"}
            className="w-full bg-transparent border-none outline-none text-[19px] font-heading font-bold text-foreground placeholder:text-muted-foreground/50 mb-1"
          />
          <p className="text-[11px] text-muted-foreground/70 font-body mb-3">
            {fmtDate(Date.now())} · {isNe ? "अफलाइन उपलब्ध" : "Available offline"}
          </p>
          <textarea
            value={draft.body}
            onChange={(e) => setDraft((d) => ({ ...d, body: e.target.value }))}
            placeholder={isNe ? "यहाँ लेख्नुहोस्…" : "Start writing…"}
            rows={12}
            className="w-full bg-transparent border-none outline-none resize-none text-[15.5px] leading-relaxed font-body text-foreground placeholder:text-muted-foreground/50 min-h-[46vh]"
          />
        </div>

        {/* footer — delete (existing notes only) */}
        {!isNew && (
          <div className="shrink-0 border-t border-border/40 px-4 py-2.5 bg-background/95">
            {confirmId === editingId ? (
              <div className="flex items-center gap-2">
                <span className="flex-1 text-[13px] font-body text-destructive">{isNe ? "नोट मेट्ने?" : "Delete this note?"}</span>
                <button onClick={() => remove(editingId)} className="px-3 py-1.5 rounded-lg bg-destructive/10 text-destructive text-[13px] font-body font-semibold">
                  {isNe ? "मेट्नुहोस्" : "Delete"}
                </button>
                <button onClick={() => setConfirmId(null)} className="px-3 py-1.5 rounded-lg bg-muted text-[13px] font-body">
                  <X className="w-4 h-4" />
                </button>
              </div>
            ) : (
              <button
                onClick={() => setConfirmId(editingId)}
                className="flex items-center gap-1.5 text-[13px] font-body text-muted-foreground hover:text-destructive transition-colors"
              >
                <Trash2 className="w-4 h-4" /> {isNe ? "नोट मेट्नुहोस्" : "Delete note"}
              </button>
            )}
          </div>
        )}
      </div>
    );
  }

  /* ── list view ── */
  return (
    <div ref={fitRef} className="fit-h max-w-2xl mx-auto flex flex-col overflow-hidden bg-background">
      {/* header — back · title · new */}
      <div className="flex items-center gap-2 px-3 py-2.5 border-b border-border/40 shrink-0 bg-background/95">
        <button onClick={onBack} className="p-2 -ml-1 rounded-lg hover:bg-muted text-muted-foreground" aria-label={isNe ? "पछाडि" : "Back"}>
          <ChevronLeft className="w-6 h-6" />
        </button>
        <div className="flex-1 flex items-center gap-2">
          <div className="w-8 h-8 rounded-lg bg-amber-500/15 flex items-center justify-center shrink-0">
            <StickyNote className="w-4 h-4 text-amber-500" />
          </div>
          <h2 className="text-[17px] font-heading font-bold text-foreground truncate">
            {isNe ? "मेरा नोटहरू" : "My Notes"}
          </h2>
          {notes.length > 0 && (
            <span className="text-[12px] font-body text-muted-foreground">({notes.length})</span>
          )}
        </div>
        <button
          onClick={() => openEditor(null)}
          className="flex items-center gap-1.5 px-3 py-2 rounded-xl bg-green-500 text-white text-[13px] font-body font-semibold shadow-sm active:bg-green-600 transition-colors"
        >
          <Plus className="w-4 h-4" /> {isNe ? "नोट" : "New"}
        </button>
      </div>

      {/* search */}
      {notes.length > 0 && (
        <div className="relative px-3 pt-3 shrink-0">
          <input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder={isNe ? "नोट खोज्नुहोस्…" : "Search notes…"}
            className="w-full h-10 bg-muted/40 border border-border/30 rounded-xl pl-9 pr-3 text-[14px] font-body outline-none focus:border-green-500/40"
          />
          <Search className="absolute left-6 top-1/2 -translate-y-1/2 w-4 h-4 text-muted-foreground" />
        </div>
      )}

      <div className="flex-1 min-h-0 overflow-y-auto nice-scroll px-3 py-3">
        {notes.length === 0 ? (
          <div className="flex flex-col items-center justify-center pt-16 text-center">
            <div className="w-14 h-14 rounded-2xl bg-amber-500/10 flex items-center justify-center mb-3">
              <StickyNote className="w-7 h-7 text-amber-500" />
            </div>
            <p className="text-[15px] font-body font-semibold text-foreground">
              {isNe ? "कुनै नोट छैन" : "No notes yet"}
            </p>
            <p className="text-[13px] font-body text-muted-foreground mt-1 max-w-[26ch]">
              {isNe ? "नोट थप्न माथि \"नोट\" थिच्नुहोस्। नोटहरू फोनमै सुरक्षित रहन्छन्।" : "Tap \"New\" to write your first note. Notes are saved on your phone — they work offline."}
            </p>
          </div>
        ) : filtered.length === 0 ? (
          <p className="text-center text-[13px] font-body text-muted-foreground pt-10">
            {isNe ? "कुनै नोट भेटिएन" : "No notes match your search"}
          </p>
        ) : (
          <div className="space-y-2">
            {filtered.map((n) => (
              <button
                key={n.id}
                onClick={() => openEditor(n)}
                className="w-full flex items-start gap-3 px-3.5 py-3 rounded-2xl border border-border/40 bg-card text-left hover:bg-muted/30 active:bg-muted/50 transition-colors group"
              >
                <div className="flex-1 min-w-0">
                  <p className="text-[15.5px] font-body font-semibold text-foreground truncate">
                    {n.title || (isNe ? "शीर्षक नभएको नोट" : "Untitled note")}
                  </p>
                  <p className="text-[13px] font-body text-muted-foreground truncate mt-0.5">
                    {(n.body || "").replace(/\s+/g, " ").slice(0, 80) || (isNe ? "(खाली नोट)" : "(empty note)")}
                  </p>
                  <p className="text-[11px] font-body text-muted-foreground/60 mt-1">{fmtDate(n.updatedAt)}</p>
                </div>
                <Pencil className="w-4 h-4 text-muted-foreground/30 group-hover:text-muted-foreground/60 mt-1 shrink-0" />
              </button>
            ))}
          </div>
        )}

        {/* Verse notes — read-only, written from the Bible reader */}
        {verseNotes.length > 0 && (
          <div className="mt-6">
            <p className="text-[11px] font-body font-semibold text-muted-foreground uppercase tracking-wide px-1 mb-2">
              {isNe ? "वचन नोटहरू" : "Verse notes"}
            </p>
            <div className="space-y-2">
              {verseNotes
                .sort((a, b) => (b[1]?.updatedAt || 0) - (a[1]?.updatedAt || 0))
                .map(([key, vn]) => (
                  <div key={key} className="rounded-2xl border border-border/30 bg-muted/20 px-3.5 py-3">
                    <p className="text-[10px] font-body font-semibold text-accent uppercase tracking-wide mb-1">
                      {key.replace(/_/g, " ")}
                    </p>
                    <p className="text-[13px] font-body text-foreground/80 leading-relaxed line-clamp-3">{vn.text}</p>
                  </div>
                ))}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
