package com.neko.music.data.manager

import android.content.Context
import android.widget.Toast
import com.neko.music.R
import com.neko.music.data.api.ExternalPlaylistPullApi
import com.neko.music.data.api.ExternalPullCallbacks
import com.neko.music.debug.NekoLog as Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * 站外歌单导入任务管理。
 *
 * 导入在应用级协程作用域中运行，用户切换页面或操作其他功能时不会中断；
 * 开始与完成结果通过 Toast 提示，完成后通知当前歌单页刷新数据。
 */
object ExternalPlaylistImportManager {

    private const val TAG = "ExternalPlaylistImport"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val api = ExternalPlaylistPullApi()

    private val _completed = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val completed: SharedFlow<Unit> = _completed.asSharedFlow()

    fun start(
        context: Context,
        source: String,
        externalPlaylistId: String,
        targetPlaylistId: Int?,
        targetPlaylistName: String?,
        token: String,
    ) {
        val appContext = context.applicationContext
        Toast.makeText(appContext, R.string.import_playlist_started, Toast.LENGTH_SHORT).show()
        scope.launch {
            try {
                api.pull(
                    source = source,
                    externalPlaylistId = externalPlaylistId,
                    targetPlaylistId = targetPlaylistId,
                    targetPlaylistName = targetPlaylistName,
                    token = token,
                    callbacks = ExternalPullCallbacks(
                        onDone = { summary ->
                            showImportSummaryToast(
                                context = appContext,
                                added = summary.imported + summary.existed,
                                failed = summary.failed,
                            )
                            _completed.tryEmit(Unit)
                        },
                        onError = { message ->
                            Toast.makeText(
                                appContext,
                                appContext.getString(R.string.import_netease_import_failed, message),
                                Toast.LENGTH_LONG,
                            ).show()
                            _completed.tryEmit(Unit)
                        },
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // api.pull 内部已回调 onError，这里只兜底记录未预期异常
                Log.e(TAG, "后台导入异常", e)
            }
        }
    }

    private fun showImportSummaryToast(
        context: Context,
        added: Int,
        failed: Int,
    ) {
        val text = when {
            failed > 0 && added > 0 ->
                context.getString(R.string.import_netease_import_partial, added, failed)
            added > 0 ->
                context.getString(R.string.import_netease_import_success, added)
            else ->
                context.getString(
                    R.string.import_netease_import_failed,
                    context.getString(R.string.import_netease_no_matched_to_import),
                )
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }
}
