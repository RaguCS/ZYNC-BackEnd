# ZYNC — Astra DB (Cassandra) Connection Setup

## What Goes Here

```
infra/astra/
  secure-connect-zync.zip    ← Downloaded from Astra Console (GITIGNORED)
  README.md                  ← This file
```

> **⚠️ The secure connect bundle (`secure-connect-*.zip`) is gitignored. Every developer must download their own copy.**

---

## Step-by-Step Setup

### 1. Create Database

1. Go to [astra.datastax.com](https://astra.datastax.com)
2. Click **Create Database**
3. Settings:
   - **Database name**: `zync`
   - **Database type**: `Serverless (Non-Vector)`
   - **Provider**: Google Cloud / AWS / Azure (pick closest to your Supabase region)
   - **Region**: pick the closest one to you
4. Click **Create Database** — wait ~2 minutes for it to become ACTIVE

### 2. Create Keyspace

1. Open your `zync` database in Astra Console
2. Go to the **Settings** tab (or **Add Keyspace** button)
3. Create keyspace: **`zync_chat`**
4. (Future) Create keyspace: `zync_party` — for Watch Party chat logs

### 3. Generate Application Token

1. Go to **Organization Settings** → **Token Management**
2. Select role: **Database Administrator**
3. Click **Generate Token**
4. **Save these immediately** (shown only once):
   - `Client ID` → this is your username
   - `Client Secret` → this is your password
   - `Token` → starts with `AstraCS:...` (used for REST/Document APIs, not needed for CQL driver)

### 4. Download Secure Connect Bundle

1. Open your `zync` database → **Connect** tab
2. Click **Download Secure Connect Bundle**
3. Save the file as: `infra/astra/secure-connect-zync.zip`

### 5. Configure Application Properties

Add to `chatservice/src/main/resources/application.properties`:

```properties
# ── Astra DB (Cassandra) ──
spring.cassandra.schema-action=CREATE_IF_NOT_EXISTS
spring.cassandra.keyspace-name=zync_chat
datastax.astra.secure-connect-bundle=infra/astra/secure-connect-zync.zip
datastax.astra.client-id=<YOUR_CLIENT_ID>
datastax.astra.client-secret=<YOUR_CLIENT_SECRET>
```

Or better — use environment variables:

```properties
datastax.astra.client-id=${ASTRA_CLIENT_ID}
datastax.astra.client-secret=${ASTRA_CLIENT_SECRET}
```

---

## Which Services Use Astra DB

| Service | Keyspace | Data Stored |
|---|---|---|
| Chat Service | `zync_chat` | Messages, read receipts, typing indicators |
| Watch Party Service (future) | `zync_party` | Party chat logs, sync events |

All other services (Auth, User, Movie, Streaming) use **Supabase PostgreSQL only**.

---

## Connection Architecture

```
Chat Service
  ├── Supabase PostgreSQL (zync_chat schema)
  │     └── conversations, conversation_members, polls (relational)
  └── Astra DB Cassandra (zync_chat keyspace)
        └── messages, read_receipts, reactions (high-throughput time-series)
```

The Chat Service uses **dual databases**:
- **PostgreSQL** for relational data that needs JOINs (conversations, members, settings)
- **Cassandra** for append-heavy time-series data (messages, receipts, reactions)

---

## Troubleshooting

| Problem | Fix |
|---|---|
| `FileNotFoundException: secure-connect-zync.zip` | Download the bundle and place it at `infra/astra/secure-connect-zync.zip` |
| `AuthenticationException` | Check Client ID and Client Secret — regenerate token if needed |
| `InvalidKeyspaceException` | Create the `zync_chat` keyspace in Astra Console → Settings |
| `Connection timeout` | Check your network/VPN — Astra requires outbound HTTPS on port 29042 |
| `SchemaAction errors` | Make sure `spring.cassandra.schema-action=CREATE_IF_NOT_EXISTS` is set |

---

## Security Notes

- **Never commit** `secure-connect-zync.zip` to Git (it contains TLS private keys)
- **Never commit** Client ID / Client Secret in plain text in properties files
- For production: use environment variables or a secrets manager (Vault, AWS Secrets Manager)
- The `.gitignore` at repo root already excludes `infra/astra/secure-connect-*.zip`

