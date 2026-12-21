import crypto from 'node:crypto';
import { expect, test } from '@playwright/test';

const stamp = Date.now();

test.describe('DECKKNOB Feed Parity Visual & Functional QA', () => {
  test.setTimeout(60_000);

  test('renders real Firestore Feed, modals, genre tabs, and zero overflow', async ({ page }, testInfo) => {
    const email = `dk.feed.${testInfo.project.name}.${stamp}@example.com`;
    const pass = `Dk!${crypto.randomBytes(10).toString('hex')}`;
    const username = `feed_${testInfo.project.name.replace('-', '_')}_${stamp}`;

    const pageErrors: string[] = [];
    page.on('pageerror', (err) => pageErrors.push(err.message));

    // Register synthetic account -> lands on Feed /
    await page.goto('/register', { waitUntil: 'domcontentloaded' });
    await page.getByLabel('Username').fill(username);
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Password', { exact: true }).fill(pass);
    await page.getByRole('button', { name: 'Create Account' }).click();
    await expect(page).toHaveURL(/\/$/, { timeout: 15_000 });

    // Wait for Stories strip and Genre tabs
    await expect(page.getByRole('button', { name: /Your story/i })).toBeVisible({ timeout: 10_000 });
    await page.waitForTimeout(1500);

    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1
    );
    expect(overflow, `Horizontal overflow on Feed (${testInfo.project.name})`).toBe(false);

    await page.screenshot({
      path: `test-results/feed-qa/${testInfo.project.name}-feed.png`,
    });

    // Open Story Editor modal & close
    await page.getByRole('button', { name: /Your story/i }).click();
    await expect(page.getByText('Create Story')).toBeVisible();
    await page.getByRole('button', { name: 'Close story editor' }).click();

    // Open Post Composer modal & close
    const postBtn = page.getByRole('button', { name: /POST/i }).first();
    await postBtn.click();
    await expect(page.getByText('Create Post')).toBeVisible();
    await page.getByRole('button', { name: 'Close post composer' }).click();

    // Switch genre tab to Afro House -> verify empty or filtered state renders cleanly
    await page.getByRole('button', { name: 'Afro House', exact: true }).click();
    await page.waitForTimeout(500);

    expect(pageErrors).toEqual([]);
  });
});
