#!/usr/bin/env bash
# Bootstrap dependencies unavailable from Maven Central into the runner's Maven repository.
set -euo pipefail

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

install_bundle MeshForge meshforge 1.2.0 3fae0e09fc3f0d16d66c9c1da172316ff7f5cf3887aa8c7a6e8a942e69fce94e
checkout fastnoiselitenouveau c59a9f31c158241753340e63eea78343e6192662 noise
install_modules noise noisegen-lib
