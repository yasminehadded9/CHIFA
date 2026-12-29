plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.chifaa"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.chifaa"
        minSdk = 26
        // 34 : évite l'affichage "bord à bord" imposé à partir d'Android 15
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Adresse de l'API CHIFAA (HTTPS). 10.0.2.2 = le PC vu depuis l'émulateur Android.
        // Téléphone réel branché en USB : chifaa.apiUrl=https://localhost:8443/api/v1 dans
        // gradle.properties, puis « adb reverse tcp:8443 tcp:8443 ».
        val apiUrl = (project.findProperty("chifaa.apiUrl") as String?) ?: "https://10.0.2.2:8443/api/v1"
        buildConfigField("String", "API_BASE_URL", "\"$apiUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // Tests d'interface : animations coupées pour des tests stables
    testOptions {
        animationsDisabled = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    implementation(libs.viewpager2)
    implementation(libs.recyclerview)

    testImplementation(libs.junit)
    // org.json réel pour les tests JVM (dans android.jar, ses méthodes sont vides)
    testImplementation(libs.json)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
