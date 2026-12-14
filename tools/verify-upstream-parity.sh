#!/usr/bin/env bash
# Verifies that the ported engine is still byte-identical to the pinned NanoPond reference.
#
# GUI files are expected to differ: EvoUI localises their user visible strings. The core
# simulation (VM, cell model, RNG, simulation loop) must never drift from upstream.
set -euo pipefail

REF="${NANOPOND_REF:-a291ca2bdd8a5ee3e2f48381f497554a6a2b6511}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

echo "Fetching NanoPond $REF"
curl -sSL "https://github.com/ppareit/NanoPond/archive/${REF}.tar.gz" -o "$TMP/nanopond.tar.gz"
tar xzf "$TMP/nanopond.tar.gz" -C "$TMP"
SRC="$TMP/NanoPond-$REF"

if [ ! -d "$SRC" ]; then
  echo "Reference tree not found at $SRC" >&2
  exit 1
fi

CORE_FILES=(
  "app/src/main/java/be/ppareit/nanopond/core/Cell.java"
  "app/src/main/java/be/ppareit/nanopond/core/NanoPond.java"
  "app/src/main/java/be/ppareit/nanopond/core/MTRandom.java"
  "app/src/main/java/be/ppareit/nanopond/core/Instruction.kt"
  "app/src/main/java/be/ppareit/nanopond/core/GenomeFormat.kt"
  "app/src/main/java/be/ppareit/nanopond/core/GenomeValidation.kt"
  "app/src/main/java/be/ppareit/android/GameLoopView.kt"
  "app/src/main/java/be/ppareit/android/Utils.kt"
  "app/src/main/java/be/ppareit/nanopond/utils/CharSequenceUtil.kt"
)

status=0
for file in "${CORE_FILES[@]}"; do
  if ! diff -q "$SRC/$file" "$file" > /dev/null; then
    echo "DRIFT: $file differs from NanoPond $REF" >&2
    diff -u "$SRC/$file" "$file" | head -40 >&2 || true
    status=1
  fi
done

TEST_FILES=(
  "app/src/test/java/be/ppareit/nanopond/core/CellTest.kt"
  "app/src/test/java/be/ppareit/nanopond/core/GenomeFormatTest.kt"
  "app/src/test/java/be/ppareit/nanopond/core/GenomeValidationTest.kt"
  "app/src/test/java/be/ppareit/nanopond/core/NanoPondTest.kt"
  "app/src/test/java/be/ppareit/nanopond/core/NanoPondReportTest.kt"
)
for file in "${TEST_FILES[@]}"; do
  if ! diff -q "$SRC/$file" "$file" > /dev/null; then
    echo "DRIFT: $file differs from NanoPond $REF" >&2
    status=1
  fi
done

echo
echo "Localised GUI files (string literals only may differ):"
for file in \
  "app/src/main/java/be/ppareit/nanopond/gui/NanoPondActivity.kt" \
  "app/src/main/java/be/ppareit/nanopond/gui/InfoPanels.kt" \
  "app/src/main/java/be/ppareit/nanopond/gui/CellEditorDialog.kt" \
  "app/src/main/java/be/ppareit/nanopond/gui/NanoPondView.kt"; do
  added=$(diff "$SRC/$file" "$file" | grep -c '^[<>]' || true)
  echo "  $file: $added differing lines"
done

if [ "$status" -eq 0 ]; then
  echo
  echo "Core parity OK against NanoPond $REF"
fi
exit "$status"