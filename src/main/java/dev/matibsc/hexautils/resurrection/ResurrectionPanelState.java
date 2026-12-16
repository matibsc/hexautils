package dev.matibsc.hexautils.resurrection;

import dev.matibsc.hexautils.network.ResurrectionPanelPayload;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Screen-independent, bounded page state; server validation remains authoritative. */
public final class ResurrectionPanelState {
    public static final int PAGE_SIZE = ResurrectionPanelPayload.PAGE_SIZE, MAX_CACHED_PAGES = 5;
    private static final long PAGE_RETRY_NANOS = 5_000_000_000L;
    private final Map<Integer, List<ResurrectionPanelPayload.Entry>> pages = new LinkedHashMap<>(8, .75f, true);
    private final Map<Integer, Long> pendingPages = new HashMap<>();
    private final UUID session;
    private ResurrectionPanelPayload snapshot;
    private ResurrectionPanelPayload.Entry selected;
    private int offset;
    private boolean confirming;
    private String error = "";

    public ResurrectionPanelState(ResurrectionPanelPayload snapshot) {
        session = snapshot.session();
        update(snapshot);
    }

    public UUID session() { return session; }
    public ResurrectionPanelPayload snapshot() { return snapshot; }
    public ResurrectionPanelPayload.Entry selected() { return selected; }
    public int offset() { return offset; }
    public boolean isConfirming() { return confirming; }
    public String error() { return error; }
    public int cachedPageCount() { return pages.size(); }

    public boolean update(ResurrectionPanelPayload update) {
        if (!session.equals(update.session())) return false;
        snapshot = update;
        if (update.status() == ResurrectionPanelPayload.ERROR) failConfirmation(update.message());
        if (update.page() >= 0 && (update.status() == ResurrectionPanelPayload.OPEN
                || update.status() == ResurrectionPanelPayload.UPDATE
                || !update.entries().isEmpty() || update.totalBanned() == 0)) {
            pages.put(update.page(), List.copyOf(update.entries()));
            pendingPages.remove(update.page());
            while (pages.size() > MAX_CACHED_PAGES) pages.remove(pages.keySet().iterator().next());
        }
        offset = Math.clamp(offset, 0, maximumOffset());
        return true;
    }

    public int maximumOffset() { return Math.max(0, snapshot.totalBanned() - ResurrectionPanelLayout.VISIBLE_ROWS); }

    public boolean scroll(int nextOffset) {
        if (confirming) return false;
        int next = Math.clamp(nextOffset, 0, maximumOffset());
        if (next == offset) return false;
        offset = next;
        return true;
    }

    public ResurrectionPanelPayload.Entry entry(int absoluteIndex) {
        if (absoluteIndex < 0 || absoluteIndex >= snapshot.totalBanned()) return null;
        var page = pages.get(absoluteIndex / PAGE_SIZE);
        int index = absoluteIndex % PAGE_SIZE;
        return page == null || index >= page.size() ? null : page.get(index);
    }

    public int nextMissingPage(long now) {
        if (confirming) return -1;
        pendingPages.entrySet().removeIf(entry -> now - entry.getValue() > PAGE_RETRY_NANOS);
        if (snapshot.totalBanned() <= 0) return -1;
        int first = offset / PAGE_SIZE;
        int last = Math.min(snapshot.totalBanned() - 1, offset + ResurrectionPanelLayout.VISIBLE_ROWS - 1) / PAGE_SIZE;
        for (int page = first; page <= last; page++)
            if (!pages.containsKey(page) && !pendingPages.containsKey(page)) return page;
        return -1;
    }

    public void requested(int page, long now) { pendingPages.put(page, now); }

    /** The reference presents the bounded ban list one selected head at a time. */
    public boolean navigate(int index) {
        if (confirming) return false;
        int next = Math.clamp(index, 0, maximumOffset());
        boolean changed = next != offset;
        offset = next;
        selected = entry(offset);
        error = "";
        return changed;
    }
    public void selectVisibleEntry() {
        if (!confirming && selected == null) selected = entry(offset);
    }

    public void select(ResurrectionPanelPayload.Entry entry) {
        if (confirming || entry == null) return;
        selected = entry;
        error = "";
    }

    public boolean canConfirm() { return selected != null && !confirming; }

    public boolean beginConfirmation() {
        if (!canConfirm()) return false;
        confirming = true;
        error = "";
        return true;
    }

    public void failConfirmation(String message) {
        confirming = false;
        error = message;
    }
}
