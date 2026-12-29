#!/usr/bin/env bash
set -euo pipefail
[[ "$RELEASE_VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
: "${SIGNING_KEY:?Missing Maven signing key}" "${SIGNING_PASSWORD:?Missing Maven signing password}"
fingerprint=57527E3F3147878F2E45803E53DDC53A45CFDF8C
export GNUPGHOME
GNUPGHOME=$(mktemp -d)
trap 'gpgconf --kill gpg-agent || true; rm -rf -- "$GNUPGHOME"' EXIT
printf '%s' "$SIGNING_KEY" | gpg --batch --import
unset SIGNING_KEY
gpg --batch --list-secret-keys "$fingerprint" > /dev/null

# Build the Central bundle from the exact AAR and metadata published to Gradle consumers.
version=$RELEASE_VERSION
path=io/github/doradsoft/flip-book/$version
mkdir -p "bundle/$path"
: > central.sha256
for suffix in .aar .module .pom -sources.jar -javadoc.jar; do
  file="flip-book-$version$suffix"
  original="staged/$path/$file"
  [[ -s "$original" && ! -L "$original" ]]
  echo "$(cat "$original.sha256")  $original" | tee -a central.sha256 | sha256sum --check
  cp "$original" "bundle/$path/"
  (
    cd "bundle/$path"
    for hash in md5 sha1 sha256 sha512; do
      "${hash}sum" "$file" | cut -d' ' -f1 > "$file.$hash"
    done
    printf '%s\n' "$SIGNING_PASSWORD" | gpg --batch --pinentry-mode loopback --passphrase-fd 0 \
      --local-user "$fingerprint" --armor --detach-sign "$file"
    gpg --batch --verify "$file.asc" "$file"
  )
done
unset SIGNING_PASSWORD
(cd bundle && zip -q -r ../central.zip io)
