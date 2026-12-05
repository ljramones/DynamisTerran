#!/usr/bin/env bash
# Install checksum-pinned GitHub release bundles in the runner’s fresh Maven repository.
set -euo pipefail

mode=${1:-}
if [[ "$mode" != portable && "$mode" != full ]]; then
    echo 'Usage: ci-dependencies.sh portable|full' >&2
    exit 2
fi
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT

install_bundle() {
    local project=$1 artifact=$2 version=$3 digest=$4
    local archive="$artifact-$version-maven.zip"
    curl --fail --silent --show-error --location --retry 3 \
        "https://github.com/ljramones/$project/releases/download/v$version/$archive" -o "$scratch/$archive"
    (cd "$scratch" && echo "$digest  $archive" | sha256sum --check -)
    unzip -q "$scratch/$archive" -d "$scratch"
    sh "$scratch/$artifact-$version/install.sh" -B -ntp
}

install_bundle dynamis-parent dynamis-parent 1.0.1 255cb2855ca4829ac965c10b99d61c046fd1b9b4b0f46ddaaade1c54ed761bff
install_bundle vectrix vectrix 4.1.0 ec7321e0e8c98859a84167aec7307f6880d1246f1b096841cee627be6c47abc8
install_bundle MeshForge meshforge 2.0.0-alpha.1 144500e4dcfe0682de3e277bdbb8fed0f261529f0af80af0c864ccc671c9b226
bash "$(dirname "$0")/ci-fastnoise.sh"

[[ "$mode" == full ]] || exit 0

install_bundle DynamicGPU dynamisgpu 1.17.0 3a036b2a05304f46b6f7343182e62f55b81fbfc849b9971469a24aea10b49804
install_bundle DynamisCollision dynamis-collision 1.1.2 e8a8ccf5c5d3d397e3485a160e6b05f46231d4c8553ebe658257a664980e7b4a
install_bundle animis animis 1.0.1 f591315bb94a20d4a2a6acd9685b596f5ccb6935efa91c01f723f464ae9d8bea
install_bundle DynamisPhysics dynamisphysics 0.3.1 7344574fa845b6ad5c4bbc6fc5c9d56f5820175dd04715c337a0fdc298198a53
