# Independent reference for LendFlow's golden vectors.
# Regenerate: python3 shared/finance/reference/generate_golden_vectors.py shared/finance/golden-vectors.json
# Schedules: Python Decimal (34 digits, HALF_UP to cents), written from the design's rules, not from the Java code.
# APR: plain float bisection on the present-value equation (a different method from the Java Newton-Raphson).
import json, sys, calendar
from datetime import date, timedelta
from decimal import Decimal as D, getcontext, ROUND_HALF_UP
getcontext().prec = 34
C = lambda x: x.quantize(D("0.01"), rounding=ROUND_HALF_UP)
PPY = {"MONTHLY": 12, "WEEKLY": 52}

def add_months(d, m):
    y, mo = divmod(d.month - 1 + m, 12); y += d.year; mo += 1
    return date(y, mo, min(d.day, calendar.monthrange(y, mo)[1]))

def due(d0, freq, k):
    return add_months(d0, k) if freq == "MONTHLY" else d0 + timedelta(weeks=k)

def schedule(P, rate, n, freq, method, d0):
    P = D(P); rate = D(rate); ppy = D(PPY[freq]); rows = []
    if method == "FLAT":
        I = C(P * rate * n / ppy); rp = C(P / n); ri = C(I / n); bal = P; il = I
        for k in range(1, n + 1):
            p = bal if k == n else rp; i = il if k == n else ri
            bal -= p; il -= i; rows.append((k, due(d0, freq, k), p, i, bal))
    else:
        r = rate / ppy
        A = C(P / n) if r == 0 else C(P * r / (1 - (1 + r) ** -n))
        bal = P
        for k in range(1, n + 1):
            i = C(bal * r); p = bal if k == n else A - i
            bal -= p; rows.append((k, due(d0, freq, k), p, i, bal))
    return rows

def apr(net, amounts, ppy):
    net = float(net); a = [float(x) for x in amounts]
    f = lambda i: sum(x / (1 + i) ** (k + 1) for k, x in enumerate(a)) - net
    if abs(sum(a) - net) < 1e-9: return D("0.000000")
    lo, hi = 0.0, 1.0
    while f(hi) > 0: hi *= 2
    for _ in range(300):
        mid = (lo + hi) / 2
        lo, hi = (mid, hi) if f(mid) > 0 else (lo, mid)
    return D(repr(lo * ppy)).quantize(D("0.000001"), rounding=ROUND_HALF_UP)

def fee_amount(P, fee):
    if not fee: return D("0.00")
    return C(D(P) * D(fee["value"])) if fee["type"] == "PERCENT" else C(D(fee["value"]))

def vector(name, source, P, rate, n, freq, method, d0, fee=None, rows="all"):
    d0 = date.fromisoformat(d0)
    sch = schedule(P, rate, n, freq, method, d0)
    fa = fee_amount(P, fee); net = D(P) - fa
    amounts = [p + i for _, _, p, i, _ in sch]
    ti = sum((i for _, _, _, i, _ in sch), D("0.00")); tp = sum(amounts, D("0.00"))
    pick = sch if rows == "all" else [r for r in sch if r[0] in rows]
    assert sum((p for _, _, p, _, _ in sch), D("0.00")) == D(P) and sch[-1][4] == 0
    v = {"name": name, "source": source,
         "input": {"principal": P, "annualRate": rate, "termCount": n, "frequency": freq,
                   "method": method, "disbursementDate": d0.isoformat()},
         "expected": {"installmentAmount": str(amounts[0]), "lastInstallmentAmount": str(amounts[-1]),
                      "totalInterest": str(ti), "totalOfPayments": str(tp), "fee": str(fa),
                      "netDisbursed": str(net), "financeCharge": str(ti + fa),
                      "apr": str(apr(net, amounts, PPY[freq])),
                      "installments": [{"number": k, "dueDate": dd.isoformat(), "principal": str(p),
                                        "interest": str(i), "amount": str(p + i), "balanceAfter": str(b)}
                                       for k, dd, p, i, b in pick]}}
    if fee: v["input"]["fee"] = fee
    return v

V = [
 vector("flat-monthly-basic", "Hand-checkable: I = 1000 x 0.12 x 12/12 = 120.00; 83.33 + 10.00 a month, last 83.37 + 10.00",
        "1000.00", "0.12", 12, "MONTHLY", "FLAT", "2027-01-15"),
 vector("flat-monthly-rounding-remainder", "P/n = 142.857...; six installments of 142.86, the last absorbs the remainder (142.84)",
        "1000.00", "0.10", 7, "MONTHLY", "FLAT", "2027-03-10"),
 vector("reducing-monthly-textbook", "Standard amortization table: 10,000 at 12% for 12 months = 888.49 a month",
        "10000.00", "0.12", 12, "MONTHLY", "REDUCING_BALANCE", "2027-01-15"),
 vector("reducing-monthly-30-year-mortgage", "Standard amortization table: 200,000 at 6% for 360 months = 1,199.10 a month",
        "200000.00", "0.06", 360, "MONTHLY", "REDUCING_BALANCE", "2027-02-01", rows=[1, 2, 180, 359, 360]),
 vector("reducing-monthly-percent-fee", "Independent Python reference; 3% origination fee lifts APR above the 9.9% nominal rate",
        "15000.00", "0.099", 36, "MONTHLY", "REDUCING_BALANCE", "2027-04-20", fee={"type": "PERCENT", "value": "0.03"}),
 vector("reducing-weekly-percent-fee", "Independent Python reference; weekly periods (rate / 52)",
        "5000.00", "0.15", 26, "WEEKLY", "REDUCING_BALANCE", "2027-05-03", fee={"type": "PERCENT", "value": "0.025"}),
 vector("flat-weekly-flat-fee", "Independent Python reference; flat-rate APR is far above the 18% nominal rate",
        "2500.00", "0.18", 20, "WEEKLY", "FLAT", "2027-06-07", fee={"type": "FLAT", "value": "50.00"}),
 vector("zero-rate-even-split", "0% and no fee: 12 x 100.00, APR 0",
        "1200.00", "0", 12, "MONTHLY", "REDUCING_BALANCE", "2027-01-15"),
 vector("zero-rate-remainder", "0%: 333.33, 333.33, last 333.34",
        "1000.00", "0", 3, "MONTHLY", "REDUCING_BALANCE", "2027-01-15"),
 vector("month-end-clamping", "Disbursed Jan 31: due Feb 28, Mar 31, Apr 30, May 31, Jun 30, Jul 31",
        "3000.00", "0.08", 6, "MONTHLY", "REDUCING_BALANCE", "2027-01-31"),
 vector("leap-year-february", "Disbursed Jan 31, 2028: first due date is Feb 29, 2028",
        "1200.00", "0.12", 3, "MONTHLY", "FLAT", "2028-01-31"),
 vector("single-installment", "One monthly installment: 500 + 1% interest = 505.00",
        "500.00", "0.12", 1, "MONTHLY", "REDUCING_BALANCE", "2027-01-15"),
]

# Anchors from published tables, checked before anything is written.
by = {v["name"]: v for v in V}
assert by["reducing-monthly-textbook"]["expected"]["installmentAmount"] == "888.49"
assert by["reducing-monthly-30-year-mortgage"]["expected"]["installmentAmount"] == "1199.10"
assert by["flat-monthly-basic"]["expected"]["totalInterest"] == "120.00"
# No fee => APR equals the nominal rate, give or take the effect of rounding installments to cents.
for name in ("reducing-monthly-textbook", "reducing-monthly-30-year-mortgage", "single-installment"):
    assert abs(D(by[name]["expected"]["apr"]) - D(by[name]["input"]["annualRate"])) <= D("0.00001"), name
# Flat 12% over a year is ~21.46% APR (the textbook flat-rate comparison).
assert by["flat-monthly-basic"]["expected"]["apr"] == "0.214565"
assert [i["dueDate"] for i in by["month-end-clamping"]["expected"]["installments"]] == \
       ["2027-02-28", "2027-03-31", "2027-04-30", "2027-05-31", "2027-06-30", "2027-07-31"]
assert by["leap-year-february"]["expected"]["installments"][0]["dueDate"] == "2028-02-29"

out = {"description": "Golden vectors for the LendFlow schedule engine. Amounts are USD strings in cents; "
                      "rates and APR are decimal fractions (0.12 = 12%). Shared by the Java engine (JUnit) "
                      "and, from v1.1, the TypeScript calculator (Vitest). Expected values come from an "
                      "independent reference implementation and published amortization tables, not from "
                      "the engine under test.",
       "schedules": V}
json.dump(out, open(sys.argv[1], "w"), indent=2); open(sys.argv[1], "a").write("\n")
for v in V:
    e = v["expected"]; print(f'{v["name"]:36} inst={e["installmentAmount"]:>9} last={e["lastInstallmentAmount"]:>9} int={e["totalInterest"]:>10} apr={e["apr"]}')
