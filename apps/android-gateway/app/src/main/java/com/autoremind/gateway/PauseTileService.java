package com.autoremind.gateway;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile that pauses and resumes the reminders already started in the app. */
public final class PauseTileService extends TileService {
    @Override public void onStartListening() { show(); }

    @Override public void onClick() {
        Runnable toggle = () -> {
            ReminderStore store = new ReminderStore(this);
            store.setPaused(!store.paused());
            store.addResult("", store.paused() ? "Paused all reminders" : "Resumed reminders");
            ReminderScheduler.syncAll(this, true);
            show();
        };
        if (isLocked()) unlockAndRun(toggle); else toggle.run();
    }

    private void show() {
        Tile tile = getQsTile();
        if (tile == null) return;
        ReminderStore store = new ReminderStore(this);
        boolean any = store.all().stream().anyMatch(r -> r.enabled && r.consent);
        tile.setState(!any ? Tile.STATE_UNAVAILABLE : store.paused() ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
        tile.setLabel(getString(store.paused() ? R.string.tile_paused : R.string.tile_active));
        tile.updateTile();
    }
}
