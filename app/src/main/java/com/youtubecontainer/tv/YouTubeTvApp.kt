package com.youtubecontainer.tv

import android.app.Application
import com.youtubecontainer.tv.adblock.AdBlockEngine
import com.youtubecontainer.tv.adblock.AdBlockStats
import com.youtubecontainer.tv.adblock.FilterListRepository
import com.youtubecontainer.tv.data.AppPreferences
import com.youtubecontainer.tv.sponsorblock.SponsorBlockClient

class YouTubeTvApp : Application() {

    lateinit var preferences: AppPreferences
        private set
    lateinit var adBlockEngine: AdBlockEngine
        private set
    lateinit var adBlockStats: AdBlockStats
        private set
    lateinit var filterListRepository: FilterListRepository
        private set
    lateinit var sponsorBlockClient: SponsorBlockClient
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        adBlockEngine = AdBlockEngine()
        adBlockStats = AdBlockStats()
        filterListRepository = FilterListRepository(this, preferences, adBlockEngine)
        sponsorBlockClient = SponsorBlockClient()

        // Preload built-in + cached + custom AdBlock rules immediately on startup
        filterListRepository.loadAllRulesIntoEngine()
    }
}
