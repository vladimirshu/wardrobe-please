#!/usr/bin/env bash
# AWS profile and region come from infra/deploy.config.json.
set -euo pipefail
cd "$(dirname "$0")"
python3 scripts/deploy_spa.py
