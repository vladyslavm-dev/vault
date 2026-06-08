import { defineConfig, devices } from '@playwright/test';

export default defineConfig({
  testDir: './e2e',
  // Sequential: tests share workspace state via cookies
  fullyParallel: false,
  forbidOnly: !!process.env['CI'],
  retries: process.env['CI'] ? 1 : 0,
  workers: 1,
  reporter: process.env['CI'] ? [['list'], ['html']] : 'html',
  timeout: 60_000,

  use: {
    baseURL: 'http://localhost:4200',
    trace: 'on-first-retry',
    screenshot: 'only-on-failure',
    actionTimeout: 10_000,
  },

  projects: [
    {
      name: 'chromium',
      use: {
        ...devices['Desktop Chrome'],
        ...(process.env['CI'] ? { channel: 'chrome' as const } : {}),
      },
    },
  ],

  webServer: [
    {
      command: 'cd ../backend && SPRING_PROFILES_ACTIVE=dev CORS_ALLOWED_ORIGIN=http://localhost:4200 ./gradlew bootRun',
      url: 'http://localhost:8080/actuator/health',
      reuseExistingServer: !process.env['CI'],
      timeout: 120_000,
    },
    {
      command: 'npm start',
      url: 'http://localhost:4200',
      reuseExistingServer: !process.env['CI'],
      timeout: 120_000,
    },
  ],
});
