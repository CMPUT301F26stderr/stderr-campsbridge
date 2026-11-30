// Debug builds only: starts the demo agent with the app process, without any hook in production code.

package io.github.CMPUT301F26stderr.campsbridge.demo

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri

/**
 * Starts [DemoAgent] when the app process starts. Android creates registered providers before any activity,
 * so this needs no call from the app itself. It serves no data.
 */
class DemoAgentStarter : ContentProvider() {
    /**
     * Starts the agent.
     * @return Always true: the provider is ready.
     */
    override fun onCreate(): Boolean {
        (context?.applicationContext as? Application)?.let(DemoAgent::start)
        return true
    }

    /**
     * Serves nothing.
     * @param uri Ignored.
     * @param projection Ignored.
     * @param selection Ignored.
     * @param selectionArgs Ignored.
     * @param sortOrder Ignored.
     * @return Always null.
     */
    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? =
        null

    /**
     * Serves nothing.
     * @param uri Ignored.
     * @return Always null.
     */
    override fun getType(uri: Uri): String? =
        null

    /**
     * Stores nothing.
     * @param uri Ignored.
     * @param values Ignored.
     * @return Always null.
     */
    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? =
        null

    /**
     * Deletes nothing.
     * @param uri Ignored.
     * @param selection Ignored.
     * @param selectionArgs Ignored.
     * @return Always 0.
     */
    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int =
        0

    /**
     * Updates nothing.
     * @param uri Ignored.
     * @param values Ignored.
     * @param selection Ignored.
     * @param selectionArgs Ignored.
     * @return Always 0.
     */
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int =
        0
}
