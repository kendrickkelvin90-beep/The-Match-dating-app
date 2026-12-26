package com.beyondthebinary.match.auth

data class DiscoverProfile(
    val id: String,
    val displayName: String,
    val age: Int?,
    val genderIdentity: String?,
    val interestedIn: String?,
    val bio: String?,
    val city: String?,
    val verified: Boolean,
    val distanceKm: Double?
)
