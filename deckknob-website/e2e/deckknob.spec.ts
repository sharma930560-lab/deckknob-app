import { expect, test } from '@playwright/test';

const PROTECTED_ROUTES = [
  '/',
  '/explore',
  '/klyps',
  '/events',
  '/studio',
  '/messages',
  '/notifications',
  '/profile',
  '/settings',
  '/admin',
];

test.describe('DECKKNOB Auth Gate & Login Screen E2E', () => {
  test('unauthenticated root visibly redirects to DECKKNOB Login screen', async ({ page }, testInfo) => {
    const pageErrors: string[] = [];
    page.on('pageerror', (err) => pageErrors.push(err.message));

    await page.goto('/', { waitUntil: 'domcontentloaded' });
    await expect(page).toHaveURL(/\/auth/);
    await expect(page.getByRole('heading', { name: 'Welcome back' })).toBeVisible();
    await expect(page.getByLabel('Email')).toBeVisible();
    await expect(page.getByLabel('Password', { exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Sign In' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Continue with Google' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Forgot password?' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Create account' })).toBeVisible();

    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1
    );
    expect(overflow, 'Horizontal overflow on login screen').toBe(false);
    expect(pageErrors).toEqual([]);

    await page.screenshot({
      path: `test-results/phase-7/screenshots/${testInfo.project.name}-login.png`,
    });
  });

  test('show/hide password toggle, register, reset, and validation work visibly', async ({ page }, testInfo) => {
    await page.goto('/auth', { waitUntil: 'domcontentloaded' });
    const pw = page.getByLabel('Password', { exact: true });
    await pw.fill('secret123');
    await expect(pw).toHaveAttribute('type', 'password');
    await page.getByRole('button', { name: 'Show password' }).click();
    await expect(pw).toHaveAttribute('type', 'text');
    await page.getByRole('button', { name: 'Hide password' }).click();
    await expect(pw).toHaveAttribute('type', 'password');

    // Invalid email validation
    await page.getByLabel('Email').fill('not-an-email');
    await page.getByRole('button', { name: 'Sign In' }).click();
    await expect(page.getByRole('alert')).toContainText(/valid email/i);

    // Register screen
    await page.getByRole('button', { name: 'Create account' }).click();
    await expect(page.getByRole('heading', { name: 'Create your account' })).toBeVisible();
    await expect(page.getByLabel('Username')).toBeVisible();
    await page.screenshot({
      path: `test-results/phase-7/screenshots/${testInfo.project.name}-register.png`,
    });

    // Reset password screen
    await page.getByRole('button', { name: 'Back to Sign In' }).click();
    await page.getByRole('button', { name: 'Forgot password?' }).click();
    await expect(page.getByRole('heading', { name: 'Reset password' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Send Reset Link' })).toBeVisible();
  });

  test('all protected routes redirect unauthenticated users cleanly to /auth', async ({ page }) => {
    const pageErrors: string[] = [];
    page.on('pageerror', (err) => pageErrors.push(err.message));

    for (const route of PROTECTED_ROUTES) {
      await page.goto(route, { waitUntil: 'domcontentloaded' });
      await expect(page).toHaveURL(/\/auth/);
      await expect(page.getByRole('heading', { name: 'Welcome back' })).toBeVisible();
    }
    expect(pageErrors).toEqual([]);
  });
});
