package com.jellypop.game

import android.app.Activity
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Opt-in rewarded ads only: nothing is shown anywhere in the game unless the player
 * taps a locked skin and chooses to watch. Nothing is even loaded until the player
 * opens an ad-skin page.
 *
 * The ad unit id comes from app/build.gradle.kts: Google's TEST unit in debug builds,
 * the real Jelly Pop unit in release builds.
 */
class Ads(private val activity: Activity) {

    private val unitId = activity.getString(R.string.admob_rewarded_id)

    private var ad: RewardedAd? = null
    private var loading = false
    private var started = false
    private var consentAsked = false

    /** True when the last load failed (e.g. no internet). Cleared by the next attempt. */
    var failed = false
        private set

    val isReady get() = ad != null

    /** Ask for consent (EU / UK, shown by Google only where the law needs it), then start loading. */
    fun prepare() {
        if (ad != null || loading) return
        if (!consentAsked) {
            consentAsked = true
            val info = UserMessagingPlatform.getConsentInformation(activity)
            info.requestConsentInfoUpdate(activity, ConsentRequestParameters.Builder().build(), {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    if (info.canRequestAds()) startAndLoad()
                }
            }, {
                // consent service unreachable: load anyway if an earlier choice allows it
                if (info.canRequestAds()) startAndLoad() else failed = true
            })
            if (info.canRequestAds()) startAndLoad()
            return
        }
        startAndLoad()
    }

    private fun startAndLoad() {
        if (!started) {
            started = true
            Thread { MobileAds.initialize(activity) {} }.start()
        }
        load()
    }

    private fun load() {
        if (ad != null || loading) return
        loading = true
        failed = false
        RewardedAd.load(activity, unitId, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
            override fun onAdLoaded(loaded: RewardedAd) {
                loading = false
                ad = loaded
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                loading = false
                ad = null
                failed = true
            }
        })
    }

    /** EU/UK players must be able to change their ad consent later: true when Google says so. */
    val privacyOptionsRequired: Boolean
        get() = UserMessagingPlatform.getConsentInformation(activity).privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun showPrivacyOptions() {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { }
    }

    /** Shows the ad; [onReward] runs only if the player watched it to the end. */
    fun show(onReward: () -> Unit, onFail: () -> Unit) {
        val a = ad ?: run { onFail(); return }
        ad = null
        a.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { load() }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { onFail(); load() }
        }
        a.show(activity) { onReward() }
    }
}
