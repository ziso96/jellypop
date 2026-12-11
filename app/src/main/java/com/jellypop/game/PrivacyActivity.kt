package com.jellypop.game

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

/** Shows the privacy policy bundled with the game (assets/privacy.html), works offline. */
class PrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val web = WebView(this)
        web.settings.javaScriptEnabled = false
        web.webViewClient = object : WebViewClient() {
            // links to Google's policies open in the browser
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme == "http" || url.scheme == "https") {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.toString())))
                    return true
                }
                return false
            }
        }
        val lang = resources.configuration.locales[0].language
        val anchor = when (lang) { "az" -> "#az"; "ru" -> "#ru"; else -> "#en" }
        web.loadUrl("file:///android_asset/privacy.html$anchor")
        setContentView(web)
    }
}
