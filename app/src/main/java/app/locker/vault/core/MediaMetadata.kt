package app.locker.vault.core

/**
 * Groups of personal metadata that can be removed from shared or stored media.
 * Photos use LOCATION, DEVICE, DATE, SOFTWARE and OTHER; videos use LOCATION, DATE, DEVICE
 * and OTHER (titles, artists and other tags).
 */
enum class MetadataField {
    LOCATION,
    DEVICE,
    DATE,
    SOFTWARE,
    OTHER
}
