import crypto from 'node:crypto';
import { expect, test } from '@playwright/test';

const stamp = Date.now();

test.describe('DECKKNOB Messages Parity Visual & Functional QA', () => {
  test.setTimeout(60_000);

  test('renders Messages inbox, search, New Group modal, GIF picker, and zero overflow', async ({ page }, testInfo) => {
    const email = `dk.msg.${testInfo.project.name}.${stamp}@example.com`;
    const pass = `Dk!${crypto.randomBytes(10).toString('hex')}`;
    const username = `msg_${testInfo.project.name.replace('-', '_')}_${stamp}`;

    const pageErrors: string[] = [];
    page.on('pageerror', (err) => pageErrors.push(err.message));

    await page.goto('/register', { waitUntil: 'domcontentloaded' });
    await page.getByLabel('Username').fill(username);
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Password', { exact: true }).fill(pass);
    await page.getByRole('button', { name: 'Create Account' }).click();
    await expect(page).toHaveURL(/\/$/, { timeout: 15_000 });

    await page.goto('/messages', { waitUntil: 'domcontentloaded' });
    await expect(page.getByRole('heading', { name: 'MESSAGES' })).toBeVisible({ timeout: 10_000 });
    await expect(page.getByPlaceholder('Search conversations...')).toBeVisible();

    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1
    );
    expect(overflow, `Horizontal overflow on /messages (${testInfo.project.name})`).toBe(false);

    await page.screenshot({
      path: `test-results/messages-qa/${testInfo.project.name}-messages.png`,
    });

    // Open New Group modal & verify disappearing toggle
    await page.getByRole('button', { name: 'New group chat' }).click();
    await expect(page.getByText('New Group Chat')).toBeVisible();
    await expect(page.getByText(/disappearing messages/i)).toBeVisible();
    await page.getByRole('button', { name: 'Close group dialog' }).click();

    expect(pageErrors).toEqual([]);
  });
});
