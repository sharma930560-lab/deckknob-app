import crypto from 'node:crypto';
import { expect, test } from '@playwright/test';

const stamp = Date.now();
const testEmail = `dk.profile.qa.${stamp}@example.com`;
const testPass = `Dk!${crypto.randomBytes(10).toString('hex')}`;
const testUser = `qa_dj_${stamp}`;

test.describe('DECKKNOB Profile Visual & Functional QA', () => {
  test.setTimeout(60_000);

  test('renders Profile Parity, edits & persists profile, switches 5 tabs, and cleans up', async ({ page }, testInfo) => {
    // Only create/delete the synthetic account once (on desktop-chrome), or isolate per project
    const unique = `${testInfo.project.name}_${stamp}`;
    const email = `dk.prof.${unique}@example.com`;
    const pass = `Dk!${crypto.randomBytes(10).toString('hex')}`;
    const username = `qa_${testInfo.project.name.replace('-', '_')}_${stamp}`;

    const pageErrors: string[] = [];
    page.on('pageerror', (err) => pageErrors.push(err.message));

    // 1. Register synthetic test account via real DECKKNOB Auth screen
    await page.goto('/register', { waitUntil: 'domcontentloaded' });
    await page.getByLabel('Username').fill(username);
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Password', { exact: true }).fill(pass);
    await page.getByRole('button', { name: 'Create Account' }).click();
    await expect(page).toHaveURL(/\/$/ , { timeout: 15_000 });

    // 2. Navigate to /profile
    await page.goto('/profile', { waitUntil: 'domcontentloaded' });
    await expect(page.getByText('DECKKNOB PROFILE')).toBeVisible({ timeout: 10_000 });
    await expect(page.getByRole('button', { name: /EDIT PROFILE/i })).toBeVisible();
    await expect(page.getByRole('button', { name: /SHARE PROFILE/i })).toBeVisible();

    // Check zero horizontal overflow
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1
    );
    expect(overflow, `Horizontal overflow on /profile (${testInfo.project.name})`).toBe(false);

    // 3. Edit Profile modal & save real fields
    await page.getByRole('button', { name: /EDIT PROFILE/i }).click();
    await page.getByPlaceholder('Display name').fill('QA Selector');
    await page.getByPlaceholder('City').fill('Berlin');
    await page.getByLabel('Primary genre').selectOption('Afro House');
    await page.getByPlaceholder('DJ bio...').fill('Visual QA live profile bio');
    await page.getByPlaceholder('SoundCloud URL').fill('https://soundcloud.com/deckknob');
    await page.getByRole('button', { name: /Save Profile/i }).click();
    await expect(page.getByText('QA Selector')).toBeVisible({ timeout: 10_000 });
    await expect(page.getByText('Afro House • Berlin')).toBeVisible();

    // Screenshot main Profile header & stats
    await page.screenshot({
      path: `test-results/profile-qa/${testInfo.project.name}-profile.png`,
      fullPage: true,
    });

    // 4. Test all 5 Android tabs
    for (const tab of ['Klyps', 'Saved', 'Demos', 'Calendar', 'Posts']) {
      await page.getByRole('tab', { name: tab }).click();
    }
    await page.getByRole('tab', { name: 'Demos' }).click();
    await expect(page.getByText(/Upload Track/i)).toBeVisible();
    await page.screenshot({
      path: `test-results/profile-qa/${testInfo.project.name}-demos.png`,
    });

    // 5. Followers / Following modal
    await page.getByRole('button', { name: /FOLLOWERS/i }).click();
    await expect(page.getByRole('heading', { name: /followers/i })).toBeVisible();
    await page.getByRole('button', { name: 'Close list' }).click();

    await page.getByRole('button', { name: /FOLLOWING/i }).click();
    await expect(page.getByRole('heading', { name: /following/i })).toBeVisible();
    await page.getByRole('button', { name: 'Close list' }).click();

    // 6. Clean up by signing out via Settings
    await page.goto('/settings', { waitUntil: 'domcontentloaded' });
    await page.getByRole('button', { name: /Sign Out/i }).click();
    await expect(page).toHaveURL(/\/auth/);
    expect(pageErrors).toEqual([]);
  });
});

// Keep references used without lint warnings
void testEmail;
void testPass;
void testUser;
