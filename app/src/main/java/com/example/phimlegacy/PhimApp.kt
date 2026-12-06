package com.example.phimlegacy

import android.app.Activity
import android.app.Application
import android.os.Bundle

class PhimApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        // Mỗi khi một màn hình dừng (ẩn/thoát app) -> tự ghi log ra bộ nhớ trong
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStopped(activity: Activity) { AutoBackup.exportAsync(activity) }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
