import crypto from 'node:crypto';
import { expect, test } from '@playwright/test';

const stamp = Date.now();

test.describe('DECKKNOB Klyps & Music Studio Parity Visual & Functional QA', () => {
  test.setTimeout(60_000);

  test('renders Klyps and Music Studio cleanly without overflow or runtime errors', async ({ page }, testInfo) => {
    const email = `dk.ks.${testInfo.project.name}.${stamp}@example.com`;
    const pass = `Dk!${crypto.randomBytes(10).toString('hex')}`;
    const username = `ks_${testInfo.project.name.replace('-', '_')}_${stamp}`;

    const pageErrors: string[] = [];
    page.on('pageerror', (err) => pageErrors.push(err.message));

    await page.goto('/register', { waitUntil: 'domcontentloaded' });
    await page.getByLabel('Username').fill(username);
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Password', { exact: true }).fill(pass);
    await page.getByRole('button', { name: 'Create Account' }).click();
    await expect(page).toHaveURL(/\/$/, { timeout: 15_000 });

    // ── Klyps ──
    await page.goto('/klyps', { waitUntil: 'domcontentloaded' });
    await page.waitForTimeout(1200);

    const klypsOverflow = await page.evaluate(
      () => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1
    );
    expect(klypsOverflow, `Horizontal overflow on /klyps (${testInfo.project.name})`).toBe(false);

    // Either live Klyp player OR honest empty state should render
    const hasKlypPlayer = (await page.locator('video').count()) > 0;
    const hasEmptyKlyps = await page.getByText('No Klyps yet.').isVisible().catch(() => false);
    expect(hasKlypPlayer || hasEmptyKlyps, 'Expected Klyps player or empty state').toBe(true);

    await page.screenshot({
      path: `test-results/klyps-studio-qa/${testInfo.project.name}-klyps.png`,
    });

    // ── Music Studio ──
    await page.goto('/studio', { waitUntil: 'domcontentloaded' });
    await expect(page.getByRole('heading', { name: 'Music Studio' })).toBeVisible({ timeout: 10_000 });
    await expect(page.getByText('Local Key, BPM & Demucs Stems')).toBeVisible();
    await expect(page.getByText('₹0 Local')).toBeVisible();
    await expect(page.getByText('Upload Music (MP3, WAV, M4A, FLAC, OGG)')).toBeVisible();

    await page.waitForTimeout(1000);
    const studioOverflow = await page.evaluate(
      () => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1
    );
    expect(studioOverflow, `Horizontal overflow on /studio (${testInfo.project.name})`).toBe(false);

    await page.screenshot({
      path: `test-results/klyps-studio-qa/${testInfo.project.name}-studio.png`,
    });

    expect(pageErrors).toEqual([]);
  });
});
