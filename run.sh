#!/usr/bin/env bash
# CFERS - build everything and start a window or a scenario.
#   ./run.sh        -> P2 resource catalog window (browser, editor, search)
#   ./run.sh s3     -> Scenario S3 (Builder + maintenance closure)
#   ./run.sh s4     -> Scenario S4 (Flyweight)
set -e
cd "$(dirname "$0")"
mkdir -p out
javac --release 8 -Xlint:-options -d out $(find cfers -name '*.java')
case "${1:-}" in
  s3) java -cp out cfers.demo.Scenarios s3 ;;
  s4) java -cp out cfers.demo.Scenarios s4 ;;
  *)  java -cp out cfers.gui.catalog.CatalogScreens ;;
esac
