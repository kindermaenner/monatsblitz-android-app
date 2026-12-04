# Monatsblitz REST API Reference (Android Client)

Base path: `/wp-json/monatsblitz/v1`

Global Headers:
* `X-MB-Key`: Regular API key for tournament operations.
* `X-MB-Api-Version: 1`: Client API version (server returns `HTTP 426` on incompatible version).
* `X-MB-Maintenance-Key`: Admin / maintenance key for protected endpoints (`DELETE /player/{id}`, `GET /auth/verify`, `POST /tournament/reopen`, `POST /recreatePosts`).

---

## Players

* `GET /players`
  * Returns all players (`id`, `forename`, `surname`, `rufname?`, `last_participated?`).

* `POST /player`
  * Creates a new player or returns the ID if the player already exists. Also supports batch payloads.
  * Body (JSON): `forename`, `surname`, `rufname` (optional).

* `PUT /player/{id}`
  * Updates an existing player's `forename`, `surname`, and optional `rufname` (Header: `X-MB-Key`).
  * Returns `HTTP 400` on missing/invalid data, `HTTP 404` if not found, `HTTP 409` on duplicate `(forename, surname, rufname)`.
  * Response: `{ success, player_id, forename, surname, rufname }`.

* `DELETE /player/{id}` *(Admin: `X-MB-Maintenance-Key`)*
  * Permanently deletes an unreferenced player (checks `tournament_players`, `games`, `results`).
  * Returns `HTTP 404` if not found, `HTTP 409` if still referenced.
  * Response: `{ success, player_id, deleted }`.

---

## Tournaments

* `GET /tournaments`
  * Returns all tournaments (`id`, `date`, `mode`, `round_count`, `status`, `daily_number`, `label`, `counts_for_ranking`, `start_time?`, `player_ids`, `withdrawn_player_ids`).

* `GET /tournament/{id}`
  * Returns tournament details including `player_ids` and `withdrawn_player_ids`.

* `POST /tournament`
  * Creates a new tournament (or resets/reuses an existing open tournament on the same date unless `confirm_parallel = true`).
  * Body (JSON): `date` (`YYYY-MM-DD`), `mode`, `round_count` (optional, default `1`), `daily_number` (optional), `label` (optional), `counts_for_ranking` (optional, default `true`), `confirm_parallel` (optional, default `false`), `player_ids` (optional array of remote player IDs).

* `POST /tournament/withdraw`
  * Marks a player as withdrawn (`has_left = 1`) in an open tournament.
  * Body (JSON): `tournament_id`, `player_id`, `has_left` (default `1`).

* `POST /tournament/player`
  * Adds a player mid-tournament to an open tournament.
  * Body (JSON): `tournament_id`, `player_id`.

---

## Games

* `GET /games/{tournament_id}`
  * Returns all games for a tournament (`id` / `game_id`, `tournament_id`, `leg_type`, `player1_id`, `player2_id`, `result`).

* `POST /game`
  * Creates or updates (upsert) a single game or a batch via `games`.
  * Body (JSON, batch): `tournament_id`, `games: [{ game_id?, player1_id, player2_id, leg_type, result }]`.
  * Result values: `1:0`, `0:1`, `0.5:0.5`, `+:-`, `-:+`, `=:=`, `offen`.
  * Returns `HTTP 403` if the tournament is already `finalized`.

---

## Results & Finalization

* `GET /results/{tournament_id}`
  * Returns all stored final results for a tournament.

* `POST /result`
  * Creates or updates player results (single or batch via `results: [{ player_id, points, rank }]`).
  * Returns `HTTP 403` if the tournament is already `finalized`.

* `POST /finalize`
  * Marks the tournament `finalized`, publishes/updates the monthly WordPress post, and updates the yearly page.
  * Body (JSON): `tournament_id`, `withdrawn_player_ids` (optional), `round_count` (optional).
  * Response: `{ success, tournament_id, post_id, post_updated, published }`.

* `POST /buildYearPage`
  * Creates or updates the static yearly page (`{ year }`).

---

## Modes

* `GET /modes`
  * Returns all modes in the catalog (`[{ id, name }]`).

* `POST /mode`
  * Creates a new mode (`{ name }`, max 50 chars) or returns existing ID.
  * Response: `{ success, id, name }`.

---

## Admin / Maintenance (`X-MB-Maintenance-Key`)

* `GET /auth/verify`
  * Verifies the maintenance key and returns `{ valid, role, api_version, capabilities }`.

* `POST /tournament/reopen`
  * Reopens a finalized tournament (`{ tournament_id }`).
  * Response: `{ success, tournament_id, status, already_open, message }`.

* `POST /recreatePosts`
  * Recreates all tournament posts on the server.
  * Response: `{ processed, succeeded, failed, errors, success }`.
