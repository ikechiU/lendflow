# Testing LendFlow

How to test every part of LendFlow, by hand in the demo and with the automated suites.

- [1. Before you start](#1-before-you-start)
- [2. The demo data](#2-the-demo-data)
- [3. Manual test scripts](#3-manual-test-scripts)
- [4. Automated tests](#4-automated-tests)
- [5. API testing](#5-api-testing)
- [6. Resetting](#6-resetting)

---

## 1. Before you start

| Where | URL | Notes |
|---|---|---|
| Production demo | https://lendflow.ikechi.dev | Shared with visitors; reset daily at 10:00 UTC |
| Local | http://localhost:5173 (frontend), http://localhost:8080 (API) | See *Running locally* in the README |
| API docs | `/api/docs` | Swagger UI, on either host |

**Signing in.** The login page has one-click demo logins (**Continue as Borrower**, and so on). Once signed in, the **View as** switch in the top bar changes role without signing out.

| Role | Demo user | Approval limit |
|---|---|---|
| Borrower | Jordan Avery | — |
| Loan Officer | Sam Okafor | $10,000 |
| Admin | Morgan Chen | $100,000 |

**Payments are Stripe test mode.** Use card `4242 4242 4242 4242`, any future expiry date and any CVC. Never use a real card.

**Dates come from the business date**, not your computer's clock. The Admin's **Time machine** (on Home) moves it forward, and servicing runs straight away for the new date. When it is ahead, the top bar shows the business date.

---

## 2. The demo data

Every reset seeds the same starting state, dated to end today. Loan and application numbers change between resets, so find them by borrower name: **Loans** and **Queue** have a **Find a borrower** box.

There are two parts:

- **The loan book:** a made-up year of lending behind the dashboard. 300 borrowers, 600 applications and 450 loans (the named ones below included), about 65 of them paid off. Portfolio at risk is close to 12% (PAR 1), 7% (PAR 30), 3.5% (PAR 60) and 1.5% (PAR 90) whatever the day. Late loans have collection calls and promises on file.
- **The named borrowers below**, who the scripts in this guide use. Nothing happens to their loans unless you do it.

When the time machine moves forward, borrowers in the loan book who are up to date pay each installment on its due date. About 1 in 50 monthly payments is missed, and those loans then stay late.

### Products

| Code | Product | Amount | Term | Rate | Method | Fee |
|---|---|---|---|---|---|---|
| PERSONAL | Personal loan | $1,000–$35,000 | 6–60 months | 12.99% | Reducing balance | 2% |
| AUTO | Auto loan | $5,000–$75,000 | 12–72 months | 7.49% | Reducing balance | $150 flat |
| BUSINESS_WEEKLY | Small business cash-flow loan | $2,000–$50,000 | 26–104 weeks | 9.5% | Flat | 1.5% |

All three: 3-day grace period, 5% late fee.

### Named loans

| Borrower | Loan | State on the day of a reset |
|---|---|---|
| Taylor Brooks | $12,500 auto, 48 months | Nothing paid; payment 1 about 29 days overdue with a late fee |
| Jordan Avery (demo borrower) | $3,000 personal, 12 months | Payment 1 paid on time; up to date |
| Quinn Harper | $4,000 business, 26 weeks | Paid week 1, then missed two; overdue with late fees |

### Application queue

| Borrower | Amount | Status | What it tests |
|---|---|---|---|
| Jordan Avery | $6,000 personal | Submitted | The borrower's own application |
| Riley Thompson | $7,500 personal | Submitted | Officer can approve alone |
| Drew Patel | $9,000 business | Submitted | Officer can approve alone |
| Avery Nguyen | $24,000 auto | Submitted | Above the officer's limit: needs a second approval |
| Casey Martin | $18,000 personal | Pending second approval | Admin gives the second approval |
| Sydney Clarke | $15,000 personal | Declined | History |

---

## 3. Manual test scripts

Each script lists steps and what you should see. Work through them in order after a reset for the cleanest run.

### 3.1 Public pages (signed out)

1. Open `/`. **Expect:** the landing page with the **Price a loan** calculator, filled in with $10,000 over 12 months at 12%: $888.49 a month, 12% APR.
2. Change the amount, term in months, rate and interest method. **Expect:** the payment, APR, total interest and total repaid update at once, also while you drag a slider. Switching to **Flat** at the same rate gives a much higher APR (21.46% for the starting figures).
3. Enter an amount of 50. **Expect:** "Enter $100 to $1,000,000". The last valid figures stay on screen.
4. Open **See the full schedule**. **Expect:** every installment.
5. Enter $100 over 360 months at 100%. **Expect:** "This amount is too small for that many payments."
6. Load the page, go offline (DevTools, Network, Offline) and change the amount. **Expect:** the figures still update, because the browser does the math.
7. Open `/does-not-exist`. **Expect:** "This page doesn't exist".

The calculator is not tied to a product, so it uses general limits and no fees. It counts from your device's date and ignores the time machine.

### 3.2 Registration and email confirmation

1. Open `/register`. Enter a name, an email you control and a password of at least 10 characters.
2. **Expect:** signed in as a new Borrower. Home says "Confirm your email to get payment reminders".
3. Open the email and follow its link within 24 hours. **Expect:** "Email confirmed".
4. Before confirming, open **Inbox** and choose **Send the confirmation email again** straight away. **Expect:** "We sent a confirmation email a moment ago". You can ask again after 5 minutes; an email that failed or was skipped does not start that wait.
5. Try a 5-character password, then an email that is already registered. **Expect:** a message each time ("An account with this email already exists."), and no account.

Real email needs mail settings on the server. Without them everything else here still works, but no email arrives. Limit: 5 registrations an hour per IP.

### 3.3 Borrower: applying

As **Borrower**, open **Apply**. There are four steps:

1. **Product:** pick one of the three.
2. **Amount and term.** Enter $500 for a personal loan and continue. **Expect:** you stay on this step until the amount is within the product's range. Valid figures show the payment, APR and what you receive.
3. **Income and debts:** employment, income, debt payments, housing, and an optional purpose. **Expect:** the debt-to-income ratio: green up to 36%, amber up to 43%, red above.
4. **Review:** **expect** every answer with **Edit**, the cost of borrowing, debt-to-income and the repayment schedule.

Then:

5. Leave part-way ("Draft saved" shows at the top) and come back through **My applications**. **Expect:** your answers are kept.
6. Submit. **Expect:** *Submitted*, "Waiting for a loan officer", and the application appears in the officer's **Queue**.
7. Choose **Withdraw application**. **Expect:** *Withdrawn*.

Example: a $5,000 personal loan over 24 months with $5,400 income, $350 debts and $1,450 housing gives $237.69 a month, 15.04% APR and 37.7% debt-to-income (amber).

### 3.4 Officer and Admin: decisions (maker-checker)

As **Loan Officer** (Sam, $10,000 limit), open **Queue**:

1. Approve **Riley Thompson** ($7,500). **Expect:** *Approved* in one step.
2. Open **Avery Nguyen** ($24,000). **Expect:** "$24,000.00 is above your $10,000.00 limit" and the button **Approve (1 of 2)**. Use it. **Expect:** *Pending second approval*.
3. Open **Avery Nguyen** again, still as Sam. **Expect:** Sam can't decide again: "You gave the first approval. The second decision must come from someone else."
4. Decline **Drew Patel**. Try it with no note first. **Expect:** a note is required. With a note: *Declined*, and the note shows in the timeline.

Switch to **Admin** (Morgan, $100,000 limit):

5. In the **Second approval** tab, approve **Casey Martin** and **Avery Nguyen**. **Expect:** *Approved*.

#### Credit check

The bureau is a mock: nobody real is contacted and every figure is made up. The same person always gets the same accounts. Start from freshly reset data, before the decisions above. As **Loan Officer**, open each application and click **Run credit check**:

| Borrower | Score | What to look for |
|---|---|---|
| Riley Thompson | 838, Excellent | Long clean history. The mortgage is marked "counted as housing" and left out of monthly debt |
| Jordan Avery | 753, Excellent | Reported debts match the $350 declared |
| Avery Nguyen | 784, Excellent | A warning: lenders report $730 a month, $310 more than declared. Debt-to-income is 39.4%, not 35.5% |
| Drew Patel | 597, Fair | Cards at 92% of their limits and one late payment |
| Casey Martin | 789, Excellent | Already checked by Sam before the first approval |
| Sydney Clarke (Declined) | 340, Poor | Already checked: five late payments and an account in collection |

1. Run a check. **Expect:** the button disappears, because a report is reused for 30 days, and *Credit check* is added to the timeline. The status doesn't change: a check never approves or declines anything.
2. Switch to **Borrower** and open Jordan's application. **Expect:** *Credit check* in the timeline, but no score or accounts.
3. Scores can drift by a few points after large time machine jumps, as the accounts get older.

### 3.5 Disbursement and the loan page

As **Officer** or **Admin**:

1. Open an approved application. **Expect:** a **Disburse** card with the principal, fee withheld and amount paid to the borrower (Riley: $7,500 less $150, so $7,350).
2. Choose **Disburse $7,350.00**. **Expect:** a new *Active* loan under **Loans**.
3. On the loan page, **expect:** outstanding, next payment, paid to date, days past due; the schedule; **Cost of borrowing** (APR, finance charge, amount financed, total of payments); the timeline.
4. Check the schedule's last installment: it can differ from the others by a few cents, so the balance closes at exactly $0.00.

### 3.6 Recording payments

On an active loan as **Officer**:

1. **Record a payment** for the next-due amount. **Expect:** the confirmation says how it was split; the installment turns *Paid*.
2. Pay less than an installment. **Expect:** partly paid; allocation goes late fee → interest → principal, oldest installment first.
3. On **Quinn Harper's** loan, pay one installment. **Expect:** it settles the oldest overdue one first, including its late fee.
4. Submit a payment with a double click. **Expect:** recorded once.
5. Try to pay more than the full balance. **Expect:** refused, with the most you can record.

### 3.7 Borrower: paying by card (Stripe)

As **Borrower**, open Jordan's loan:

1. **Pay by card** → **Pay $X**. **Expect:** Stripe's checkout, marked *Sandbox*, with the same amount.
2. Enter `4000 0000 0000 0002`, any future date and any CVC. **Expect:** "Your card was declined" on Stripe's page.
3. Use the back arrow at the top left. **Expect:** back on the loan page, "Payment cancelled. Nothing was charged."
4. Start again and pay with `4242 4242 4242 4242`. **Expect:** back on the loan page, then a paid message; the payment is in **Payments** and the timeline.

**Testing locally:** Stripe confirms payments with a webhook, which can't reach `localhost` by itself. Step 4 stops at "Payment received, posting shortly" and the loan doesn't change, unless you forward webhooks with the [Stripe CLI](https://docs.stripe.com/stripe-cli) and give the backend the signing secret it prints. Test the full flow on the hosted demo.

A replayed Stripe event never records twice; `PaymentTests` covers this.

### 3.8 Time machine, servicing and late fees

As **Admin**, on **Home**:

1. Note the business date. Click **+30 days**. **Expect:** the date moves and "(30 days ahead)" shows.
2. Open **Taylor Brooks'** loan (**Loans**, then search for *Taylor*). **Expect:** more installments *Overdue*, a late fee on each once it is more than 3 days late, and days past due up.
3. Click **+30 days** again. **Expect:** no installment is charged a second late fee.
4. Open **Loans**. **Expect:** a line saying when daily servicing last ran, how many installments went overdue and how many late fees it charged.

The time machine can go up to 730 days ahead in total. **Return to today** wipes and reseeds the demo (§6).

### 3.9 Reminders, Inbox and email

A payment is reminded three days before its due date and again on the day. A time machine jump creates the reminders of every day it passes, dated as they would have been. They all reach the Inbox, but a jump emails only those whose due date hasn't already passed.

1. As **Borrower**, note the next payment date on Jordan's loan. On a fresh demo, **Inbox** says "No reminders yet".
2. As **Admin**, click **+30 days**. As **Borrower**, **expect** an unread count on **Inbox** and two reminders: "Payment 2 of $267.94 is due on …" and "… is due today". Each arrives once, however often you jump.

To test email, reset the demo, then:

3. As **Borrower**, enter your address under **Email reminders** in the **Inbox** and choose **Email me reminders**. Follow the link in the email. **Expect:** "Email confirmed".
4. As **Admin**, use **+1 week** until the due date is less than a week away, then **+1 day** until it is 3 days away. **Expect:** the first reminder by email.
5. Use **+1 day** until the due date itself. **Expect:** the second email.
6. Follow the unsubscribe link in one. **Expect:** "Unsubscribed", and later reminders reach only the Inbox.
7. Under **Browser notifications**, choose **Turn on notifications**. New reminders pop up while LendFlow is open in a tab. If it says "Blocked for this site", allow notifications in the browser's site settings first.

Signed in with your own account instead of the demo one, **Inbox** has a **Turn off email reminders** button once your address is confirmed.

Addresses are deleted at the daily reset. Limit: 5 reminder sign-ups an hour per IP.

### 3.10 Early payoff

On any **active** loan:

1. **Expect** a **Pay off early** card: total, principal, interest to date, late fees, and *Interest saved*.
2. Check the figure: installments already due in full + the running installment's interest for the days elapsed + the principal of all later installments.
3. **As Borrower:** **Pay off $X by card** → Stripe test card. On the hosted demo, **expect:** the loan closes with "Paid off … Paying early saved $X in interest."
4. **As Officer:** **Record a payoff** → **Record payoff**. **Expect:** same result.
5. On the closed loan's schedule, **expect:** waived interest struck through with "$X waived" under it, and the payment summarised as "Settled #a–#b: …".
6. As **Admin**, open the payoff form on a loan, move the time machine forward in a second tab, then submit in the first. **Expect:** "The payoff today is $X. Check the new figure and try again." Nothing is recorded.

A card payoff confirmed after the quote changed is applied as an ordinary payment and waives nothing.

### 3.11 Collections

As **Officer** or **Admin**, open **Collections**:

1. **Expect:** late loans, most overdue first, with tabs 1–30 / 31–60 / 61–90 / 90+ days and counts. On a fresh demo: about 45 loans, with Taylor Brooks and Quinn Harper in 1–30 days. Most others already have calls logged; those two have none.
2. Move the time machine **+30 days**. **Expect:** loans move to later buckets.
3. Open a loan → **Collections** card → log **No answer**. **Expect:** it appears in the contact log and the timeline; *Last contact* updates on the queue.
4. Log **Promise to pay** with an amount and a date. **Expect:** *Promised*. A date more than 60 days ahead, or in the past, is refused.
5. Record a payment of at least the promised amount. **Expect:** *Kept*.
6. Log another promise, then move the time machine past its date without paying. **Expect:** *Broken*.
7. As **Borrower**: **expect** no Collections in the menu, and no Collections card on the loan page.

### 3.12 Dashboard (Officer, Admin)

1. **Expect:** active loans, outstanding principal, past due, disbursed this month, and a **Most overdue** list.
2. **Portfolio at risk** (about 12%, 7%, 3.5% and 1.5% on a fresh demo): PAR 1 / 30 / 60 / 90 — the share of outstanding principal on loans more than that many days late. PAR 30 equals the aging chart's groups from 31 days up.
3. **Aging** and **Collections** charts; each has **Show as table**.
4. Move the time machine **+90 days** and come back. **Expect:** PAR 30 rises to somewhere near 18%, loans shift into later aging groups, and the Collections chart shows payments received in the months passed.

### 3.13 Products (Admin only)

1. **Products** → **New product**. **Expect:** it appears in **Apply** for borrowers.
2. Try a minimum amount above the maximum, or a rate of 150%. **Expect:** refused, with the reason.
3. Edit a product, untick **Offered to borrowers** and save. **Expect:** an *Inactive* label; borrowers can no longer pick it, and existing loans still work.

### 3.14 Security and access

1. As **Borrower**, open another borrower's loan by URL (`/app/loans/<id>`). **Expect:** "This page doesn't exist, or you don't have access to it."
2. As **Borrower**, open `/app/dashboard` and `/app/collections`. **Expect:** "Your role doesn't have access to this page."
3. As **Borrower** or **Officer**, open `/app/products`. **Expect:** "Products are managed by admins."
4. Signed out, open `/app/loans`. **Expect:** sent to the login page, then back to your loans once you sign in.
5. Reload the page while signed in. **Expect:** still signed in (refresh token cookie).
6. Sign in with a wrong password 11 times in a minute. **Expect:** "Email or password is incorrect" ten times, then "Too many requests" with how long to wait.

| Rate limit | Per IP |
|---|---|
| Login, demo login (each) | 10 / minute |
| Register | 5 / hour |
| Schedule preview (API only; the calculator doesn't call it) | 60 / minute |
| Card checkout | 10 / minute |
| Switching role with **View as** | 60 / minute |
| Email reminder sign-up, confirmation resend (each) | 5 / hour |

### 3.15 Dark theme

The sun or moon button is at the top right of the landing page, the sign-in and registration pages, and every page once you're signed in.

1. Click it. **Expect:** the whole page changes at once, including chips, warnings and the dashboard charts.
2. Reload. **Expect:** the theme is kept, with no flash of the other one.
3. Switch back to the theme your device uses, then change the device's own light/dark setting. **Expect:** the site follows it. If you picked the opposite of your device, it stays as you picked.
4. Open a second tab and switch there. **Expect:** the first tab changes too.

### 3.16 Mobile and accessibility

1. Resize to a phone width (375px). **Expect:** the menu becomes a row you swipe sideways, the loan schedule becomes a list, and no page scrolls sideways.
2. Press Tab through a page. **Expect:** a visible outline on each link and button in turn.
3. Each dashboard chart has **Show as table**, for anyone who can't read the chart.

---

## 4. Automated tests

| Suite | Command | What it covers |
|---|---|---|
| Backend | `cd backend && ./gradlew test` | Rules, API and database. Needs Docker (Testcontainers starts Postgres) |
| Frontend unit | `cd frontend && npm test` | Vitest: loan engine against the golden vectors, calculator, formatting, navigation, credit check card, theme switch and more |
| Frontend lint and types | `cd frontend && npm run lint && npx tsc -b` | ESLint, TypeScript |
| Frontend build | `cd frontend && npm run build` | Production bundle |
| End to end | `cd frontend && npm run e2e` | Playwright, at desktop and phone size, against the production images. Needs the stack below |
| Landing page budget | `cd frontend && npx @lhci/cli@0.17.0 autorun` | Lighthouse. Needs the stack below |
| API budget | See below | k6. Needs the stack below |
| Live site | `deploy/uptime.sh` | Health, landing page and loan pricing on the live site. GitHub runs it several times a day |

CI runs all but the last on every push to `main`, and deploys only if they pass.

Run one backend class: `./gradlew test --tests '*PayoffTests'`. Run one frontend file: `npx vitest run src/loans/allocationText.test.ts`.

### End-to-end tests and budgets

These run the whole app on http://localhost:8099: the production images, an empty Postgres, and the server's own Nginx site with its security headers. It uses no secrets and doesn't touch your local database.

```bash
docker compose -f deploy/e2e/docker-compose.yml up --build --wait
```

Run `npx playwright install chromium` in `frontend/` once, then the commands in the table. The k6 check, from the repository root:

```bash
docker run --rm --network lendflow-e2e_default -v "$PWD/deploy/e2e:/k6:ro" grafana/k6:2.4.0 run /k6/api-smoke.js
```

Stop the stack and delete its data:

```bash
docker compose -f deploy/e2e/docker-compose.yml down -v
```

| Spec | What it checks |
|---|---|
| `e2e/loan-story.spec.ts` | Borrower applies, officer checks credit, approves and pays out, a payment is recorded, admin moves 90 days on, the loan reaches Collections and the borrower's Inbox. A $24,000 loan needs two different approvers |
| `e2e/public.spec.ts` | Calculator makes no API calls, dark theme applies before the app starts, deep links survive sign-in, borrowers can't open staff pages |
| `e2e/accessibility.spec.ts` | axe (WCAG 2.2 A and AA) on public and signed-in pages in both themes, and no sideways scrolling |

Every end-to-end test also fails on a script error or anything the Content-Security-Policy blocks.

| Budget | Limit | Checked by |
|---|---|---|
| Lighthouse scores, all four categories | 95 or more | `frontend/lighthouserc.json` |
| Landing page LCP, on a simulated slow phone | 1.8 s | same |
| Landing page layout shift | 0.05 | same |
| Landing page JavaScript, compressed | 120 KB | same |
| API reads, 95th percentile | 150 ms | `deploy/e2e/api-smoke.js` |
| Dashboard, 95th percentile | 250 ms | same |
| One simulated day | 2 s | same |

### What the backend tests cover

| Area | Tests |
|---|---|
| Money math (pure) | `GoldenVectorTests`, `ScheduleInvariantTests`, `AprCalculatorTests`, `DueDateTests`, `LoanTermsTests`, `PaymentAllocatorTests`, `DelinquencyTests`, `DebtToIncomeTests`, `domain/finance/PayoffTests`; `FinanceProperties` tries random loans, payments and payoffs |
| Architecture | `ArchitectureTests`: finance code is plain Java, controllers never touch repositories, only one class reads the system clock |
| Applications | `ApplicationFlowTests`, `ApplicationStatusTests`, `MakerCheckerTests` |
| Credit checks | `CreditCheckTests`, `MockCreditBureauTests`, `CreditReportTests` |
| Loans and payments | `LoanFlowTests`, `PaymentTests`, `payment/PayoffTests` |
| Servicing | `ServicingTests` |
| Collections | `CollectionsTests` |
| Dashboard | `DashboardTests`, `PortfolioTests` |
| Auth and demo | `AuthFlowTests`, `WithoutDemoProfileTests`, `DemoTests`, `LoanBookTests` (the generated loan book, for 41 different reset days) |
| Notifications | `NotificationTests` |
| Error reports | `ErrorReportsTests`: what reaches Sentry, once and without personal data, and what is left out |
| Products, calculator, health | `ProductApiTests`, `SchedulePreviewControllerTests`, `HealthEndpointTests` |

Golden vectors live in `shared/finance/golden-vectors.json`, generated by an independent reference implementation. The Java tests and the frontend's `src/finance/quote.test.ts` both run them. `src/finance/properties.test.ts` tries random loans in the browser's engine.

---

## 5. API testing

Swagger UI at `/api/docs` lists every endpoint. To call protected ones, run `POST /api/v1/auth/demo-login` there with a role (`BORROWER`, `LOAN_OFFICER` or `ADMIN`), copy `accessToken` from the response, and paste it into **Authorize**. Pricing a loan needs no sign-in:

```bash
curl -s https://lendflow.ikechi.dev/api/v1/schedule/preview -H 'Content-Type: application/json' -d \
  '{"principal": 10000, "annualRatePercent": 12, "termCount": 12, "frequency": "MONTHLY", "method": "REDUCING_BALANCE"}'
```

Payment and payoff endpoints that change money take an `Idempotency-Key` header: send the same key twice and the second call returns the first result (200) instead of recording again (201).

---

## 6. Resetting

- **Automatic:** the demo wipes and reseeds daily at 10:00 UTC.
- **By hand:** as **Admin**, Home → **Time machine** → **Return to today**, then confirm with **Return to today and reset**. Everyone else signed in sees the reset screen.

A reset deletes every registered account, application, loan, reminder and email address, and returns the business date to today.
