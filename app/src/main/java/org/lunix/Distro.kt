package org.lunix

/** A distribution module. New distributions only need a new instance. */
data class Distro(val id: String, val name: String, val baseUrl: String, val archive: String, val shell: List<String>)

val Ubuntu = Distro(
    "ubuntu-24.04", "Ubuntu 24.04 LTS",
    "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04.4/release/",
    "ubuntu-base-24.04.4-base-arm64.tar.gz",
    listOf("/bin/bash", "--login"),
)
