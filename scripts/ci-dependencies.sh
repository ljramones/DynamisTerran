#!/usr/bin/env bash
# Bootstrap dependencies unavailable from Maven Central into the runner's Maven repository.
set -euo pipefail

mode=${1:-}
if [[ "$mode" != portable && "$mode" != full ]]; then
    echo 'Usage: ci-dependencies.sh portable|full' >&2
    exit 2
fi
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT

checkout() {
    local project=$1 revision=$2 directory="$scratch/$3"
    git init --quiet "$directory"
    git -C "$directory" fetch --quiet --depth=1 "https://github.com/ljramones/$project.git" "$revision"
    git -C "$directory" checkout --quiet --detach FETCH_HEAD
    [[ $(git -C "$directory" rev-parse HEAD) == "$revision" ]]
}

install_modules() {
    local directory=$1 modules=$2
    shift 2
    mvn -B -ntp -f "$scratch/$directory/pom.xml" -pl "$modules" -am \
        -Dmaven.test.skip=true -Dmaven.javadoc.skip=true -Dgpg.skip=true install "$@"
}

install_bundle() {
    local project=$1 artifact=$2 version=$3 digest=$4
    local archive="$artifact-$version-maven.zip"
    curl --fail --silent --show-error --location --retry 3 \
        "https://github.com/ljramones/$project/releases/download/v$version/$archive" -o "$scratch/$archive"
    (cd "$scratch" && echo "$digest  $archive" | sha256sum --check -)
    unzip -q "$scratch/$archive" -d "$scratch"
    sh "$scratch/$artifact-$version/install.sh" -B -ntp
}

install_bundle vectrix vectrix 4.1.0 ec7321e0e8c98859a84167aec7307f6880d1246f1b096841cee627be6c47abc8
install_bundle MeshForge meshforge 1.3.0 74b535df7f3503427d4c56349f0954869d05a3dafc634c706d812e9ab15d1f06
checkout fastnoiselitenouveau c59a9f31c158241753340e63eea78343e6192662 noise
install_modules noise noisegen-lib

[[ "$mode" == full ]] || exit 0

install_bundle DynamicGPU dynamisgpu 1.16.0 30ec8fa77d30ae0abf53fe519328ff6b2db92cab90d3a3dd471dbd5668724c64

# Only the Sky API is part of Terrain's runtime graph.
checkout DynamisSky 4bb40a3bfbab976f7f28117530341e77f6792a16 sky
install_modules sky dynamissky-api
checkout animis 03a58af83063a855361db204641c9113a710ef56 animis
install_modules animis animis
checkout DynamisCollision 12d37a2c4666fb2c4f0f36b5a3c091625dabd320 collision
install_modules collision collision_detection -Dmeshforge.version=1.3.0
checkout DynamisPhysics 524c7d35d750f986d2dd21b1868578a3b5567e9a physics
install_modules physics dynamisphysics-api
