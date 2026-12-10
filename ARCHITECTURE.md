# Architecture

Android owns Compose views, ViewModels and feature repositories. Supabase Auth establishes identity, PostgreSQL stores cloud-owned profiles and farm/crop data, and the advisory Edge Function holds the LLM credential. The Android disease model classifies locally. Account-scoped SQLite files hold existing local feature data while additional cloud integration is developed.

```mermaid
flowchart LR
  UI[Compose] --> VM[ViewModels]
  VM --> R[Repositories]
  R --> A[Supabase Auth]
  R --> P[PostgREST and PostgreSQL RLS]
  R --> C[Account scoped SQLite]
  R --> F[Supabase advisory function]
  F --> P
  F --> G[Groq]
  R --> W[Open-Meteo]
  R --> M[On-device LiteRT]
```
