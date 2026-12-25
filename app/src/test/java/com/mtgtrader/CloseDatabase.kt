package com.mtgtrader

import com.mtgtrader.data.AppDatabase

/**
 * Closes the database of an [AppContainer] made in a test. The container's own background work may still be opening it, and
 * closing at that very moment makes the two wait for each other forever (seen on 2026-12-25), so the opening finishes first.
 */
fun AppDatabase.closeWhenOpen() {
    openHelper.writableDatabase
    close()
}
