package io.github.nodyssey.platform

import io.github.nodyssey.data.diagnostics.NetworkTransport

/**
 * What the platform will say about the connection in use, read in one pass.
 *
 * One object rather than four calls because the four have to describe the same moment: a reader
 * switching from Wi-Fi to mobile data while 网络自检 is running should not get a report that is half
 * one network and half the other.
 */
data class NetworkSnapshot(
    val transport: NetworkTransport,
    val vpnActive: Boolean,
    val metered: Boolean,
)
