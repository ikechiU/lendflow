# LendFlow

**A loan origination and servicing platform: online applications, maker-checker approvals, flat and reducing-balance schedules, Stripe repayments and portfolio-at-risk analytics.**

[![Uptime](https://github.com/ikechiU/lendflow/actions/workflows/uptime.yml/badge.svg)](https://github.com/ikechiU/lendflow/actions/workflows/uptime.yml)
[![CI/CD](https://github.com/ikechiU/lendflow/actions/workflows/ci-cd.yml/badge.svg?branch=main)](https://github.com/ikechiU/lendflow/actions/workflows/ci-cd.yml)

**[Try the live demo](https://lendflow.ikechi.dev)** · [API docs](https://lendflow.ikechi.dev/api/docs) · [Finance tests](backend/src/test/java/dev/ikechi/lendflow/domain/finance) · [Testing guide](docs/TESTING.md)

Sign in with one click as a borrower, loan officer or admin, and switch between them at any time. No account needed.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/dashboard-dark.png">
  <img src="docs/images/dashboard.png" alt="Admin dashboard with active loans, outstanding principal, portfolio at risk, aging and collections charts">
</picture>

---

## What it does

LendFlow covers the full life of a loan, from the borrower's application to the lender's portfolio report.

| Role | What they can do |
|---|---|
| **Borrower** | Price a loan without logging in, apply in four steps, see the repayment schedule and APR before submitting, pay installments by card, pay off early, get payment reminders |
| **Loan officer** | Review applications with a debt-to-income breakdown and a credit check, approve or decline, pay out loans, record repayments, follow up late loans in Collections |
| **Admin** | Give second approval on large loans, manage loan products, watch the loan book, PAR and collections on a dashboard |

| Price a loan | Decide on an application | Follow a loan |
|---|---|---|
| [![Public loan calculator showing a monthly payment of $888.49](docs/images/calculator.png)](docs/images/calculator.png) | [![Debt-to-income breakdown and a credit check that found an undeclared debt](docs/images/decision.png)](docs/images/decision.png) | [![Loan page with its repayment schedule and early payoff quote](docs/images/loan.png)](docs/images/loan.png) |

### Highlights

- **Correct money math.** Flat and reducing-balance (amortized) schedules, origination fees and an actuarially solved APR. All calculations use `BigDecimal` in a pure domain module and are covered by golden-vector tests.
- **Instant public calculator.** A TypeScript port of the schedule engine prices loans in the browser, to the cent and without a request. Both engines must pass the same golden-vector file, so they can't drift apart. Real applications are always priced by the server.
- **Maker-checker approvals.** Loans above an officer's approval limit need a second, different approver whose limit covers the amount. This is enforced in the service layer, and a database constraint stops one person approving twice.
- **Credit checks.** An officer can pull a score and the borrower's existing accounts, and see any debts left out of the application. The bureau is a mock with made-up data behind a `CreditBureauClient` interface, where an Equifax or TransUnion style provider would plug in.
- **Stripe repayments.** Borrowers pay on Stripe Checkout. A signature-verified, idempotent webhook records each payment, so a replayed event can never post twice.
- **Time machine.** In the demo, an admin can fast-forward the business date by 1, 7, 30 or 90 days. Most borrowers keep paying, some miss a payment, and servicing runs for the new date straight away, so installments go overdue and late fees apply. Returning to today resets the demo.
- **Portfolio at risk.** PAR1, PAR30, PAR60 and PAR90, due-versus-collected trends, aging buckets and the most overdue loans.
- **Early payoff.** A borrower can settle a loan today and skip the interest still to come, with the saving shown up front.
- **Light and dark themes.** The site follows the device's setting until you pick a theme. Text meets WCAG AA contrast in both.
- **Secure by design.** Short-lived JWTs held in memory, rotating refresh tokens in HttpOnly cookies, role and ownership checks, rate limiting, a strict Content-Security-Policy and an audit log.
- **Watched in production.** Errors in the API and the browser are reported to Sentry without personal data. Sentry checks the live API every minute, and a scheduled GitHub check loads the site and prices a loan several times a day.
- **Speed budgets in CI.** Every push runs the full three-role loan story in a browser, accessibility checks, and limits on page weight and API response times. A push that fails any of them isn't deployed.

---

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4, Spring Security (JWT), Spring Data JPA, Flyway, springdoc-openapi |
| Database | PostgreSQL 16 |
| Frontend | React, Vite, TypeScript, Tailwind CSS, React Hook Form + Zod, Recharts |
| Payments | Stripe Checkout and webhooks (test mode) |
| Email | Mailjet |
| Testing | JUnit, jqwik, ArchUnit, Testcontainers, Vitest, fast-check, Playwright with axe, Lighthouse CI, k6 |
| Monitoring | Sentry (errors and uptime), scheduled live-site check on GitHub Actions |
| Infrastructure | Docker, Nginx, Cloudflare, GitHub Actions, GitHub Container Registry, Hetzner Cloud |

---

## Architecture

```
Browser ──HTTPS──▶ Cloudflare ──▶ Nginx (host)
                                   ├── /       ──▶ frontend container (React build)
                                   └── /api/   ──▶ backend container (Spring Boot) ──▶ PostgreSQL
Stripe ──webhook──▶ Cloudflare ──▶ Nginx ──▶ /api/v1/webhooks/stripe
```

- One hostname serves both the app and the API, so no CORS configuration is needed.
- All money logic lives in `backend/.../domain/finance`, with no Spring or database code, so it can be tested in isolation.
- Every date rule reads a `BusinessClock` instead of the system clock. That is what makes the time machine possible.

API documentation (Swagger UI) is served at **`/api/docs`**.

---

## Financial rules (summary)

| Rule | Behaviour |
|---|---|
| Periodic rate | Annual rate ÷ 12 (monthly) or ÷ 52 (weekly). Simple periodic rates, not actual/365 day counts |
| Precision | `BigDecimal` with `DECIMAL128` for every intermediate value; rounded half-up to cents only when stored or shown |
| Due dates | One period after disbursement. Monthly dates keep the disbursement day and clamp to month end (Jan 31 → Feb 28 → Mar 31). Due dates do not roll off weekends or holidays in the demo |
| Terms | Up to 360 monthly or 520 weekly installments. A loan too small for its term (an installment that would round to no principal) is rejected |
| Flat method | Interest on the original principal for the whole term; the last installment absorbs rounding |
| Reducing balance | Equal installments; interest on the opening balance; the final installment closes the loan to exactly 0.00, so it absorbs the compounded half-cent rounding of the level payment (about ±$1 on a 30-year 6% mortgage) |
| APR | Solved for the rate that equates the net amount disbursed to the present value of all installments (Newton–Raphson with bisection fallback) |
| Payment allocation | Oldest installment first; within an installment: penalty → interest → principal |
| Late fee | One-time fee per installment once it is more than the grace period late: the late-fee rate × the installment's unpaid principal and interest. Grace and rate are fixed on the loan at disbursement. Charged by the daily servicing job (00:05 business time, plus a catch-up at startup); rerunning never charges twice |
| Days past due | Business date − due date of the oldest unpaid installment; an installment is overdue from the day after its due date |
| Affordability | Debt-to-income ratio, with configurable green / amber / red thresholds |
| PAR*n* | Outstanding principal of loans more than *n* days past due ÷ total active outstanding principal |

The rules are proven by tests a reviewer can read: [golden vectors](shared/finance/golden-vectors.json) whose expected values come from an [independent reference implementation](shared/finance/reference/generate_golden_vectors.py) and published amortization tables, checked by [`GoldenVectorTests`](backend/src/test/java/dev/ikechi/lendflow/domain/finance/GoldenVectorTests.java), plus [invariant checks](backend/src/test/java/dev/ikechi/lendflow/domain/finance/ScheduleInvariantTests.java) across more than 1,400 schedules and [property tests](backend/src/test/java/dev/ikechi/lendflow/domain/finance/FinanceProperties.java) that try random loans, payments and payoffs.

Try it without logging in:

```bash
curl -s https://lendflow.ikechi.dev/api/v1/schedule/preview -H 'Content-Type: application/json' -d \
  '{"principal": 10000, "annualRatePercent": 12, "termCount": 12, "frequency": "MONTHLY", "method": "REDUCING_BALANCE"}'
```

The [two-page overview](docs/LendFlow-Overview.pdf) sums up the money rules, how failures are handled and how the answers are checked.

---

## Project structure

```
lendflow/
├── backend/            Spring Boot API
│   └── src/main/java/.../domain/finance   pure money and schedule logic
├── frontend/           React app (Vite + TypeScript)
├── shared/finance/     golden vectors shared by the Java engine and the TypeScript calculator
├── deploy/             Docker Compose and Nginx for the server, and the stack for end-to-end tests
├── docs/               overview, testing guide and screenshots
└── .github/workflows/  CI/CD pipeline
```

---

## Running locally

**Requirements:** Java 21, Node 22, Docker.

```bash
# 1. Start PostgreSQL
docker run -d --name lendflow-db -p 5432:5432 \
  -e POSTGRES_DB=lendflow -e POSTGRES_USER=lendflow -e POSTGRES_PASSWORD=lendflow \
  postgres:16-alpine

# 2. Backend (http://localhost:8080, Swagger at /api/docs)
cd backend
./gradlew bootRun

# 3. Frontend, in a second terminal (http://localhost:5173)
cd frontend
npm install
npm run dev
```

The `demo` profile, on by default, seeds sample data and enables the one-click demo logins. Card payments and email need your own Stripe test keys and Mailjet account; everything else works without them.

### Tests

```bash
cd backend && ./gradlew test      # unit, domain and Testcontainers integration tests
cd frontend && npm test           # Vitest
```

The [testing guide](docs/TESTING.md) covers the end-to-end tests and speed budgets, and how to try every feature by hand.

---

## Deployment

Every push to `main` runs the GitHub Actions pipeline:

1. Run the backend and frontend tests, the end-to-end tests and the speed budgets.
2. Build the backend and frontend Docker images, tagged with the commit SHA, and push them to GitHub Container Registry.
3. Connect to the server over SSH and run `docker compose pull && docker compose up -d`. Flyway migrates the database on startup.
4. Poll `/api/health` for 60 seconds. If the new version is unhealthy, roll back to the previous image and fail the job.

---

## Roadmap

**v1: first public release**
- [x] Repository, CI/CD and health endpoint live at lendflow.ikechi.dev
- [x] Schedule engine (flat and reducing balance), APR and golden-vector tests
- [x] Authentication, roles and one-click demo logins
- [x] Loan products, applications and the approval workflow with maker-checker
- [x] Disbursement, repayments and payment allocation
- [x] Daily servicing job: overdue flags, late fees and days past due
- [x] Stripe Checkout repayments with verified webhooks
- [x] Time machine and demo reset
- [x] Admin dashboard with PAR and collections charts
- [x] Public loan calculator on the landing page
- [x] In-app Inbox for notifications
- [x] Payment reminders before a due date, by email (Mailjet) or browser notification

**v1.1**
- [x] Client-side calculator engine sharing the backend's golden vectors
- [x] Dark theme
- [x] Collections view and early payoff quote
- [x] Mock credit bureau
- [x] Playwright end-to-end tests, property-based tests, ArchUnit and CI performance budgets
- [x] Error reports (Sentry) and an uptime check

---

## Demo data

The live demo uses fictional people and companies only. It resets every day at 11:00 GMT+1 (10:00 UTC), and whenever an admin returns the time machine to today. Each reset starts from the same loan book, generated from a fixed seed and priced by the app's own schedule engine: 300 borrowers, 600 applications and 450 loans over twelve months, with about 7% of the outstanding principal more than 30 days late. On top of it is a story to click through: a queue of applications (two above the officer's limit), a borrower a month behind on an auto loan, another who missed two weekly payments, and the demo borrower up to date. Please don't enter real personal information. Payments use Stripe test mode; use card `4242 4242 4242 4242` with any future expiry date and any CVC.

---

## Author

**Ikechi Ucheagwu**, backend engineer specialising in fintech and lending systems.

[ikechi.dev](https://ikechi.dev) · [LinkedIn](https://www.linkedin.com/in/ikechiucheagwu) · [GitHub](https://github.com/ikechiU) · hello@ikechi.dev

---

## License

MIT
