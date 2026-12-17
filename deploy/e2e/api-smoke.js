// API speed budgets: a few users browsing as each role. Not a load test; it catches a read that became slow.
//
//   docker run --rm --network lendflow-e2e_default -v ./deploy/e2e:/k6:ro grafana/k6:2.4.0 run /k6/api-smoke.js

import { check, group, sleep } from 'k6'
import http from 'k6/http'

const BASE = __ENV.BASE_URL || 'http://gateway'
const READS = {
  BORROWER: ['/me', '/loans', '/applications', '/notifications'],
  LOAN_OFFICER: ['/applications', '/applications/counts', '/loans', '/collections'],
  ADMIN: ['/products', '/demo/clock', '/servicing/runs'],
}

export const options = {
  vus: 5,
  duration: '20s',
  thresholds: {
    checks: ['rate==1'],
    'http_req_duration{kind:read}': ['p(95)<150'],
    'http_req_duration{kind:dashboard}': ['p(95)<250'],
    // One simulated day, with its servicing run.
    'http_req_duration{kind:day}': ['max<2000'],
  },
}

const url = (path) => `${BASE}/api/v1${path}`
const as = (token, kind) => ({ headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' }, tags: { kind } })

export function setup() {
  const tokens = {}
  for (const role of Object.keys(READS)) {
    const response = http.post(url('/auth/demo-login'), JSON.stringify({ role }), as('', 'setup'))
    if (response.status !== 200) throw new Error(`Demo login as ${role}: ${response.status} ${response.body}`)
    tokens[role] = response.json('accessToken')
  }
  // First requests measure the JVM warming up, not the API.
  for (let i = 0; i < 20; i++) {
    for (const [role, paths] of Object.entries(READS)) for (const path of paths) http.get(url(path), as(tokens[role], 'warmup'))
    http.get(url('/dashboard'), as(tokens.ADMIN, 'warmup'))
  }
  const details = {}
  for (const path of ['/loans', '/applications']) {
    const page = http.get(url(path), as(tokens.LOAN_OFFICER, 'warmup')).json()
    details[path] = `${path}/${(page.items || page.content)[0].id}`
  }
  return { tokens, details }
}

export default function ({ tokens, details }) {
  const read = (role, path, kind = 'read') => check(http.get(url(path), as(tokens[role], kind)), { [`${path.replace(/\d+/, ':id')} is 200`]: (r) => r.status === 200 })
  group('reads', () => {
    for (const [role, paths] of Object.entries(READS)) for (const path of paths) read(role, path)
    for (const path of Object.values(details)) read('LOAN_OFFICER', path)
  })
  read('ADMIN', '/dashboard', 'dashboard')
  sleep(0.2)
}

export function teardown({ tokens }) {
  for (let i = 0; i < 3; i++) {
    const response = http.post(url('/demo/time-machine'), JSON.stringify({ days: 1 }), as(tokens.ADMIN, 'day'))
    check(response, { 'a simulated day runs': (r) => r.status === 200 })
  }
}
