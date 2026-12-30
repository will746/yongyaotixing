# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.0.0] - 2026-12-30

### Added
- Android Jetpack Compose medication reminder app with customizable time slots, dosage tracking, pause/disable states, supplemental dose policies, history calendar, discomfort streak tracking, and local JSON backup.
- Alarm delivery pipeline with exact alarms, boot recovery, full-screen alarm screen, floating reminder overlay, lead reminders, and HyperOS island helper.
- Home screen `AppWidgetProvider` showing today's medication schedule and completion state.
- Family Cloud Sync engine (`FamilySyncEngine`) with MD5 incremental change detection, offline day retry queue, 6-digit 5-minute dynamic pairing codes, and record reset control.
- WeChat Mini Program family client (`wechat-miniprogram/miniprogram/`) supporting automatic `OPENID` binding recovery, multi-family switching, medication/slot management, and daily/historical dose review.
- CloudBase `familySync` cloud function (`wechat-miniprogram/cloudfunctions/familySync/`) supporting both Mini Program calls and Android HTTP gateway requests with transactional conflict checks.
- Single-source versioning via `version.properties` wired into `app/build.gradle.kts`, project docs (`AGENTS.md`, `docs/*`), and `.example` templates for local secret-free configuration.

### Security
- Externalized real deployment identifiers (`familySync.endpointUrl`, CloudBase `envId`, and WeChat `AppID`) into git-ignored local files (`local.properties`, `wechat-miniprogram/miniprogram/config.local.js`, `wechat-miniprogram/cloudbaserc.json`, `wechat-miniprogram/project.config.json`).
