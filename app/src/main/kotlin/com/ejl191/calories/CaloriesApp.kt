package com.ejl191.calories

import android.app.Application
import com.ejl191.calories.core.FoodLibrary
import com.ejl191.calories.core.Http
import com.ejl191.calories.core.OpenFoodFacts
import com.ejl191.calories.widget.CaloriesWidget
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class CaloriesApp : Application() {
    val diary by lazy { Diary(this).apply { onChange = { CaloriesWidget.redrawAll(this@CaloriesApp) } } }

    /** The USDA foods shipped in the app. Slow to read the first time, so ask from a background thread. */
    val library: FoodLibrary by lazy { FoodLibrary.read(assets.open("usda.tsv").bufferedReader()) }

    internal var openFoodFacts = OpenFoodFacts( // Tests point this at a local server.
        Http(OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()),
    )
}
