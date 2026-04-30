import { defineConfig, devices } from '@playwright/test';

export default defineConfig({
    testDir: '.',
    fullyParallel: false, // Sequential — tests build on each other's state
    forbidOnly: !!process.env.CI,
    retries: process.env.CI ? 2 : 0,
    workers: 1,
    reporter: [
        ['html', { open: 'never' }],
        ['list'],
    ],
    timeout: 30000,
    expect: {
        timeout: 10000,
    },
    use: {
        baseURL: process.env.BASE_URL || 'http://localhost:4200',
        trace: 'on-first-retry',
        screenshot: 'only-on-failure',
        video: 'retain-on-failure',
    },
    projects: [
        {
            name: 'chromium',
            use: { ...devices['Desktop Chrome'] },
        },
        {
            name: 'firefox',
            use: { ...devices['Desktop Firefox'] },
        },
    ],
    webServer: [
        {
            command: 'cd ../backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo',
            url: 'http://localhost:8080/api/market/prices',
            timeout: 60000,
            reuseExistingServer: !process.env.CI,
        },
        {
            command: 'cd ../frontend && npx ng serve --port 4200',
            url: 'http://localhost:4200',
            timeout: 60000,
            reuseExistingServer: !process.env.CI,
        },
    ],
});
