package com.yousef.dlmanager

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.yousef.dlmanager.service.DownloadController
import com.yousef.dlmanager.ui.AddDownloadDialog
import com.yousef.dlmanager.ui.theme.AppTheme
import com.yousef.dlmanager.util.LinkUtil
import com.yousef.dlmanager.util.PostResolver
import kotlinx.coroutines.launch

class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as App
        val url = LinkUtil.firstUrl(intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.dataString) ?: ""
        if (PostResolver.isPost(url)) {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(Intent.EXTRA_TEXT, url)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
            finish()
            return
        }
        setContent {
            AppTheme {
                val flow = remember { app.db.dao().observeQueues() }
                val queues by flow.collectAsStateWithLifecycle(emptyList())
                AddDownloadDialog(
                    initial = url,
                    queues = queues,
                    onDismiss = { finish() },
                    onConfirm = { urls, threads, qid ->
                        lifecycleScope.launch {
                            urls.forEach { DownloadController.enqueue(app, it, threads, qid) }
                            Toast.makeText(app, "به صف دانلود اضافه شد", Toast.LENGTH_SHORT).show()
                            finish()
                        }
                    }
                )
            }
        }
    }
}
