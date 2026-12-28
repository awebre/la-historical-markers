package com.austinwebre.lahistoricalmarkers.config

data class AppConfig(
    val apiUrl: String,
    val photosUrl: String,
    val websiteUrl: String = "https://lahistoricalmarkers.com",
    val privacyPolicyUrl: String = "https://www.termsfeed.com/live/306db7ec-6f34-4f1d-a1c8-c80b66986e01",
    val githubUrl: String = "https://github.com/awebre/la-historical-markers",
    val termsUrl: String = "https://www.termsfeed.com/live/306db7ec-6f34-4f1d-a1c8-c80b66986e01",
    val deepLinkBaseUrl: String = "lahm:///admin/marker/",
)
