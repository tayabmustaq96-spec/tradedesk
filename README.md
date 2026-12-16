# TradeDesk

A stock trading terminal for the Indian market (NSE), connected to **Angel One SmartAPI**: log in with your Angel One account, see live prices and candlestick charts, place, change and cancel orders, and track holdings, positions, P&L and funds. A built-in **paper trading** mode gives the same app with simulated prices and virtual cash, so it can be run and demoed without a broker account.

**Stack:** Java 21, Spring Boot 4, PostgreSQL, Redis, React + TypeScript (Vite), TradingView Lightweight Charts, Docker Compose.

## Features

- Login with Angel One client code, PIN and TOTP (live), or paper mode
- Watchlist with live prices; search across all ~20,000 NSE and BSE stocks
- Candlestick + volume chart (1m, 5m, 15m, 1h, 1D) that updates with each price
- Order form: market, limit, stop-loss limit, stop-loss market; delivery (CNC) or intraday (MIS)
- Order book with modify and cancel, trade book
- Holdings with total and day's P&L, intraday positions with realised and unrealised P&L
- Funds and profile
- Audit log: every order action, successful or not, saved in Postgres

## Architecture

```
React (Vite, :5173) ──/api──▶ Spring Boot (:8080) ──▶ Broker interface
                                   │                    ├── AngelBroker ──HTTPS──▶ Angel One SmartAPI
                                   │                    └── PaperBroker (simulated prices + order matching)
                                   ├── Redis: sessions, 30 s candle cache
                                   └── Postgres: order_audit table
```

Design decisions worth knowing:

- **One `Broker` interface, two implementations.** Controllers never see Angel's JSON; `AngelMapper` converts it into the app's own types (Angel sends numbers both as strings and as numbers, and empty lists as `null`). Adding another broker means one new class.
- **Angel tokens stay on the server.** The browser holds only a random session id in an `HttpOnly`, `SameSite=Strict` cookie; the Angel JWT lives in Redis. PIN and TOTP are passed straight to Angel and never stored or logged.
- **Sessions in Redis**, so restarting the backend (or running two instances) does not log users out.
- **Real money is behind a switch.** `LIVE_ORDERS_ENABLED=false` by default: in live mode you see your real data, but placing, changing and cancelling orders is refused until you turn it on. The UI also asks for confirmation before each live order.
- **Full stock list without an API call per search.** Angel One's public scrip master (40 MB, ~170,000 instruments) is streamed at startup and every morning, filtered down to NSE/BSE stocks and kept in memory. Search is instant, works in both modes and does not use up Angel's rate limit.
- **Staying under Angel's rate limits.** Angel allows about one call per second per account for the order book, positions and holdings. Account reads are kept for 2–3 seconds per user and shared, so polling panels and duplicate requests cost one call; if Angel still answers "exceeding access rate", the last good data is shown. Any order action clears the cache so changes appear at once.
- **Candle cache.** Angel strictly rate-limits historical data, so candles are cached in Redis for 30 seconds.
- **Money is `BigDecimal`** on the backend, never `double`.
- **Paper order engine.** Market orders fill at the last price; limit and stop-loss orders fill when the simulated price crosses them, checked every second. Funds and holdings are checked before an order is accepted, like a broker's risk check.

## Run it

You need Java 21, Node 20+ and Docker.

```bash
docker compose up -d                 # Postgres on 5433, Redis on 6379
cd backend && ./mvnw spring-boot:run # API on http://localhost:8080
cd frontend && npm install && npm run dev   # UI on http://localhost:5173
```

Open http://localhost:5173 and pick **Paper trading** to try it right away.

### Live mode (your Angel One account)

1. Create an app at https://smartapi.angelone.in (Trading API) to get an **API key**.
2. Turn on **TOTP** for your Angel One account and add it to an authenticator app.
3. `cp backend/.env.example backend/.env` and set `ANGEL_API_KEY`. If Angel's app settings ask for a registered or static IP, set `ANGEL_CLIENT_PUBLIC_IP` to it.
4. Restart the backend, choose **Angel One (live)** and log in with client code, PIN and the current TOTP.
5. Only when you are ready to trade real money: set `LIVE_ORDERS_ENABLED=true` in `backend/.env` and restart.

`backend/.env` is git-ignored. Never commit it.

## Deploy (one server, Docker)

`docker-compose.prod.yml` runs Postgres, Redis, the backend and Caddy (static frontend + `/api` proxy + automatic HTTPS) on one machine; only ports 80/443 are open.

```bash
# on a fresh Ubuntu 24.04 server, as root
curl -fsSL https://raw.githubusercontent.com/tayabmustaq96-spec/tradedesk/main/deploy/setup-server.sh | bash -s <site-address> <server-ip>
nano /opt/tradedesk/backend/.env    # ANGEL_API_KEY, ALLOWED_CLIENT_CODES
bash /opt/tradedesk/deploy/deploy.sh # also the command for every later update
```

Angel One blocks some cloud IPs (DigitalOcean's, for one): from such a server live mode cannot reach Angel, and the stock list cannot be downloaded. Run `deploy/upload-stock-list.sh root@<server-ip>` from your own machine to copy the list over (re-run it now and then to pick up new listings); use live mode locally, or host on a provider Angel allows.

On a public server always set `ALLOWED_CLIENT_CODES`, so only your client code can log in live with your API key. Paper mode stays open to everyone as a demo.

## Tests

```bash
cd backend && ./mvnw test
```

Covers the paper order engine (market, limit, stop-loss fills, funds and holdings checks, intraday P&L, cancel rules) and the Angel JSON mapping and error handling.

## Known limits

- Prices refresh by polling every 1.5–3 s, not Angel's WebSocket stream.
- Paper accounts live in memory and reset when the backend restarts.
- In paper mode, only the 10 default stocks start near their real price; any other stock gets a made-up (but stable) starting price, since real prices need a broker login.
- Equity (NSE/BSE cash) only; no F&O, GTT or bracket orders.
- An expired Angel session sends you back to login rather than refreshing the token.
