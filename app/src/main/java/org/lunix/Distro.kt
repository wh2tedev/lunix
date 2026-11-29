package org.lunix

/** A distribution module. Each one installs into its own directory under files/distros. */
data class Distro(
    val id: String, val name: String, val shortName: String, val osId: String,
    val baseUrl: String, val archive: String,
    val shell: List<String> = listOf("/bin/bash", "--login"),
)

val Ubuntu = Distro(
    "ubuntu-24.04", "Ubuntu 24.04 LTS", "Ubuntu", "ubuntu",
    "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04.4/release/",
    "ubuntu-base-24.04.4-base-arm64.tar.gz",
)

/** Official Debian container rootfs, pinned to one commit. Keep in step with scripts/pin-rootfs.sh. */
val Debian = Distro(
    "debian-13", "Debian 13 (trixie)", "Debian", "debian",
    "https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts/" +
        "cf1f4a45447842b45e9952e0f018ae734a7341c7/trixie/slim/oci/blobs/",
    "rootfs.tar.gz",
)

val Distros = listOf(Ubuntu, Debian)
