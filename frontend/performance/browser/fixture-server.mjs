import http from "node:http";

// Only binds loopback. No real credentials or production data are used.
export function createFixtureServer(port = 4310) {
  const accounts = [
    {
      id: "acc-1",
      name: "Cash",
      type: "cash",
      currency: "JPY",
      startingBalance: 10000,
      currentBalance: 10000,
      startingBalanceAt: "2026-10-01",
      createdAt: "2026-10-01T00:00:00Z",
    },
    {
      id: "acc-2",
      name: "MUFG",
      type: "bank",
      currency: "JPY",
      startingBalance: 90000,
      currentBalance: 90000,
      startingBalanceAt: "2026-10-01",
      providerCode: 101,
      createdAt: "2026-10-01T00:00:00Z",
    },
  ];
  const categories = [
    { id: "cat-1", name: "Food", type: "expense", icon: "utensils", color: "#ef4444", sortOrder: 1 },
    { id: "cat-2", name: "Transport", type: "expense", icon: "car", color: "#3b82f6", sortOrder: 2 },
    { id: "cat-3", name: "Salary", type: "income", icon: "banknote", color: "#10b981", sortOrder: 3 },
  ];
  const transactions = Array.from({ length: 24 }, (_, i) => ({
    transactionId: `txn-${i + 1}`,
    type: "expense",
    amount: 1000 + i * 10,
    currency: "JPY",
    txnDate: "2026-10-20",
    accountId: i % 2 ? "acc-2" : "acc-1",
    categoryId: "cat-1",
    note: `Browser fixture ${i + 1}`,
  }));
  const originalProfile = {
    id: "u-1",
    email: "demo@example.test",
    name: "Demo User",
    baseCurrency: "JPY",
    googleLinked: false,
    hasPassword: true,
  };
  let profile = { ...originalProfile };
  let polls = 0;
  let requests = [];
  const job = {
    jobId: "00000000-0000-7000-8000-000000000501",
    exportType: "TRANSACTIONS",
    format: "CSV",
    scope: "FILTERED",
    status: "COMPLETED",
    rowCount: 24,
    fileSizeBytes: 2048,
    createdAt: "2026-10-29T00:00:00Z",
    expiresAt: "2026-10-30T00:00:00Z",
  };
  const receipt = {
    receiptId: "r-1",
    receiptStatus: "REVIEW_READY",
    version: 1,
    fileName: "receipt.png",
    merchantPreview: "Demo Shop",
    totalPreview: "1200",
    currencyPreview: "JPY",
    transactionDate: "2026-10-01",
    uploadedAt: "2026-10-01T00:00:00Z",
  };
  const server = http.createServer(async (req, res) => {
    const url = new URL(req.url, "http://127.0.0.1");
    const p = url.pathname;
    if (p === "/__fixture/reset") {
      profile = { ...originalProfile };
      polls = 0;
      requests = [];
      res.end("ok");
      return;
    }
    if (p === "/__fixture/requests") {
      res.setHeader("content-type", "application/json");
      res.end(JSON.stringify(requests));
      return;
    }
    requests.push({ method: req.method, path: req.url });
    const chunks = [];
    for await (const chunk of req) chunks.push(chunk);
    let input = {};
    try {
      input = JSON.parse(Buffer.concat(chunks).toString());
    } catch {
      /* Multipart requests use the same fixture. */
    }
    let value;
    if (p === "/internal/bff/auth/login") {
      const expires = Date.now() + 86400000;
      value = {
        userId: "u-1",
        accessToken: "fixture-access",
        refreshToken: "fixture-refresh",
        accessTokenExpiresAt: expires,
        refreshTokenExpiresAt: expires + 86400000,
        idleExpiresAt: expires + 86400000,
        absoluteExpiresAt: expires + 172800000,
        familyId: "fixture-family",
        refreshTokenGeneration: 0,
        tokenType: "Bearer",
      };
    } else if (p === "/receipt-events" || p === "/receipts/events") {
      res.writeHead(200, {
        "content-type": "text/event-stream",
        "cache-control": "no-cache",
        connection: "keep-alive",
      });
      res.write(": fixture connected\n\n");
      return;
    } else if (p === "/users/me") {
      profile = { ...profile, ...input };
      value = profile;
    } else if (p === "/accounts") value = accounts;
    else if (p === "/categories") value = categories;
    else if (p === "/transactions") {
      const filtered = transactions.filter(
        (t) => !url.searchParams.get("accountId") || t.accountId === url.searchParams.get("accountId"),
      );
      const size = Number(url.searchParams.get("size") || 10),
        page = Number(url.searchParams.get("page") || 0);
      value = { items: filtered.slice(page * size, (page + 1) * size), page, size, total: filtered.length };
    } else if (p === "/notifications/unread-count") value = { count: 0 };
    else if (p === "/notifications") value = { items: [], page: 0, size: 20, total: 0 };
    else if (p === "/budgets")
      value = [
        {
          id: "b-1",
          categoryId: "cat-1",
          categoryName: "Food",
          amount: 5000,
          spent: 3500,
          remaining: 1500,
          percentage: 70,
        },
      ];
    else if (p === "/reports/net-worth")
      value = {
        baseCurrency: "JPY",
        total: 100000,
        accounts: accounts.map((a) => ({
          ...a,
          accountId: a.id,
          balance: a.currentBalance,
          balanceInBase: a.currentBalance,
        })),
      };
    else if (p === "/reports/monthly-summary")
      value = {
        baseCurrency: "JPY",
        totalIncomeInBase: 100000,
        totalExpenseInBase: 24000,
        categoryRankingInBase: [],
        summaries: [
          { currency: "JPY", incomeTotal: 100000, expenseTotal: 24000, balance: 76000, byCategory: [] },
        ],
      };
    else if (p === "/reports/cashflow-range") value = { baseCurrency: "JPY", days: [] };
    else if (p === "/reports/calendar-month") value = { month: url.searchParams.get("month"), days: [] };
    else if (p === "/reports/calendar-day")
      value = {
        date: url.searchParams.get("date"),
        incomeTotal: 0,
        expenseTotal: 0,
        net: 0,
        transferCount: 0,
        items: [],
      };
    else if (p === "/export/jobs") value = { items: [job] };
    else if (p === "/export/transactions" || p === "/export/backup") {
      polls = 0;
      value = { ...job, status: "QUEUED" };
    } else if (p.startsWith("/export/jobs/")) {
      polls++;
      value = { ...job, status: polls < 2 ? "PROCESSING" : "COMPLETED" };
    } else if (p === "/restore/history") value = [];
    else if (p === "/banks/mufg/setup")
      value = {
        eligibleAccounts: [{ ...accounts[1], type: "BANK", active: true }],
        availableRules: [],
        availableTemplates: [],
        ready: true,
      };
    else if (p === "/banks/mufg/rules" || p === "/banks/mufg/rule-templates") value = [];
    else if (p === "/mail-import/connection")
      value = {
        connectionId: "conn-1",
        forwardingAddress: "demo@inbox.example.test",
        status: "ACTIVE",
        defaultAccountId: "acc-2",
      };
    else if (p === "/mail-import/runs")
      value = {
        items: [
          {
            id: "run-1",
            range: "2w",
            status: "SUCCEEDED",
            attemptCount: 1,
            createdAt: "2026-10-01T00:00:00Z",
            updatedAt: "2026-10-01T00:01:00Z",
          },
        ],
        page: 0,
        size: 20,
      };
    else if (p === "/mail-import/candidates") value = { items: [], nextCursor: null, total: 0 };
    else if (p === "/import/csv/presets")
      value = {
        presets: [
          {
            presetId: "PAYPAY",
            schemaVersion: 1,
            label: "PayPay (JP / EN)",
            description: "PayPay CSV",
            supportedEncodings: ["UTF-8"],
            supportedDelimiters: [","],
            options: [],
          },
        ],
      };
    else if (p === "/import/csv/history") value = { items: [] };
    else if (p === "/import/csv/upload")
      value = {
        sessionId: "session-123",
        presetId: "PAYPAY",
        schemaVersion: 1,
        presetLabel: "PayPay (JP / EN)",
        detectedEncoding: "UTF-8",
        detectedDelimiter: ",",
        headers: [
          "Date & Time",
          "Amount Outgoing (Yen)",
          "Amount Incoming (Yen)",
          "Transaction Type",
          "Business Name",
          "Method",
          "Transaction ID",
        ],
        previewRows: [["2026/10/01 09:00:00", "1500", "-", "Payment", "Cafe", "PayPay Balance", "TX_1"]],
        estimatedTotalRows: 1,
        defaultOptions: { accountMode: "SINGLE_ACCOUNT", includePointTransactions: false },
        presetMetadata: {
          paypay: {
            methods: [
              {
                methodKey: "PAYPAY_BALANCE",
                displayLabel: "PayPay Balance",
                autoCreatable: true,
                combinedSource: false,
                defaultRowCount: 1,
                withPointsRowCount: 1,
              },
            ],
          },
        },
      };
    else if (p === "/transactions/import/pdf/history") value = { items: [], page: 0, size: 20, total: 0 };
    else if (p === "/transactions/import/pdf/preview")
      value = {
        previewId: "preview-1",
        parserVersion: "1",
        items: [
          {
            id: "row-0",
            txnDate: "2026-10-01",
            description: "Train",
            amountSigned: -180,
            currency: "JPY",
            type: "EXPENSE",
          },
        ],
        warnings: [],
      };
    else if (p === "/receipts/capabilities")
      value = {
        maxFileBytes: 10485760,
        maxPagesPerReceipt: 10,
        maxReceiptsPerBatch: 10,
        supportedMimeTypes: ["image/png", "image/jpeg", "application/pdf"],
        processingMode: "jp-local",
        profile: "jp-receipt-v1",
      };
    else if (p === "/receipts")
      value = {
        items: url.searchParams.get("filter") === "POSTED" ? [] : [receipt],
        nextCursor: null,
        statusCounts: { REVIEW_READY: 1, PROCESSING: 0, POSTED: 0, FAILED: 0, ALL: 1 },
      };
    else if (p === "/receipts/r-1")
      value = {
        ...receipt,
        file: { fileName: "receipt.png", contentType: "image/png", sizeBytes: 1000 },
        warnings: [],
        retryable: false,
      };
    else if (p === "/receipts/r-1/draft")
      value = {
        draftId: "draft-1",
        receiptId: "r-1",
        merchantName: "Demo Shop",
        purchasedAt: "2026-10-01",
        currency: "JPY",
        total: 1200,
        accountId: "acc-2",
        categoryId: "cat-1",
        items: [],
        warnings: [],
        version: 1,
        updatedAt: "2026-10-01T00:00:00Z",
        editable: true,
      };
    else {
      res.statusCode = 404;
      value = { error: `Unimplemented fixture: ${req.method} ${p}` };
    }
    // Same controlled backend delay for both versions, including errors.
    await new Promise((resolve) => setTimeout(resolve, 30));
    res.setHeader("content-type", "application/json");
    res.end(JSON.stringify(value));
  });
  return new Promise((resolve) => server.listen(port, "127.0.0.1", () => resolve(server)));
}

if (process.argv[1]?.endsWith("fixture-server.mjs")) {
  const server = await createFixtureServer(Number(process.env.FIXTURE_PORT || 4310));
  console.log("Fixture backend ready on loopback");
  process.on("SIGTERM", () => {
    server.closeAllConnections();
    server.close();
  });
}
