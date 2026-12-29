package com.austinwebre.lahistoricalmarkers.config

data class AppConfig(
    val apiUrl: String,
    val photosUrl: String,
    val websiteUrl: String = "https://lahistoricalmarkers.com",
    val privacyPolicyUrl: String = "https://lahistoricalmarkers.com/privacy-policy/",
    val githubUrl: String = "https://github.com/awebre/la-historical-markers",
    val termsUrl: String = "https://lahistoricalmarkers.com/privacy-policy/",
    val deepLinkBaseUrl: String = "lahm:///admin/marker/",
)
