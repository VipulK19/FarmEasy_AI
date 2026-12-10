# API documentation

| Boundary | Calls |
|---|---|
| Supabase Auth | POST /auth/v1/otp, /verify, /token?grant_type=refresh_token and /logout?scope=local |
| Profiles | GET /rest/v1/farmers filtered to the current UUID, POST /rest/v1/rpc/save_my_profile |
| Farms and crops | Authenticated PostgREST GET, POST, PATCH and DELETE. RLS checks ownership. Mutations require one returned row. |
| AI advisory | POST /functions/v1/groq-advisory with JSON prompt and language. Returns an answer string. Auth or rate failures use HTTP 401 or 429. Provider failures return a generic service error. |
| Weather | Open-Meteo forecast from the saved home coordinates. An in-process cache is keyed by coordinate pair. |

SMS delivery, payment and account deletion endpoints are separately tracked in IMPLEMENTATION_STATUS.md.
