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
install_bundle MeshForge meshforge 1.3.0 74b535df7f3503427d4c56349f0954869d05a3dafc634c706d812e9ab15d1f06
bash "$(dirname "$0")/ci-fastnoise.sh"

[[ "$mode" == full ]] || exit 0

install_bundle DynamicGPU dynamisgpu 1.16.0 30ec8fa77d30ae0abf53fe519328ff6b2db92cab90d3a3dd471dbd5668724c64
