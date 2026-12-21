import crypto from 'node:crypto';
import { expect, test } from '@playwright/test';

const stamp = Date.now();

test.describe('DECKKNOB Events Parity Visual & Functional QA', () => {
  test.setTimeout(60_000);

  test('creates, RSVPs, edits, and deletes event cleanly on live Firestore', async ({ page }, testInfo) => {
    const email = `dk.evt.${testInfo.project.name}.${stamp}@example.com`;
    const pass = `Dk!${crypto.randomBytes(10).toString('hex')}`;
    const username = `evt_${testInfo.project.name.replace('-', '_')}_${stamp}`;
    const title = `QA Event ${testInfo.project.name} ${stamp}`;
    const updatedTitle = `${title} Updated`;

    const pageErrors: string[] = [];
    page.on('pageerror', (err) => pageErrors.push(err.message));

    await page.goto('/register', { waitUntil: 'domcontentloaded' });
    await page.getByLabel('Username').fill(username);
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Password', { exact: true }).fill(pass);
    await page.getByRole('button', { name: 'Create Account' }).click();
    await expect(page).toHaveURL(/\/$/, { timeout: 15_000 });

    await page.goto('/events', { waitUntil: 'domcontentloaded' });
    await expect(page.getByRole('heading', { name: 'LIVE EVENTS' })).toBeVisible({ timeout: 10_000 });

    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1
    );
    expect(overflow, `Horizontal overflow on /events (${testInfo.project.name})`).toBe(false);

    // 1. Create event
    await page.getByRole('button', { name: 'HOST AN EVENT' }).click();
    await page.getByPlaceholder('Event title *').fill(title);
    await page.getByPlaceholder('Venue *').fill('Sub Club');
    await page.getByPlaceholder('City').fill('Berlin');
    await page.getByPlaceholder('Lineup & Description...').fill('Synthetic QA lineup');
    await page.getByRole('button', { name: 'Publish Event' }).click();
    await expect(page.getByText(title)).toBeVisible({ timeout: 10_000 });

    // Screenshot with live event card
    await page.screenshot({
      path: `test-results/events-qa/${testInfo.project.name}-events.png`,
    });

    // 2. RSVP toggle
    const card = page.locator('article', { hasText: title });
    await card.getByRole('button', { name: 'RSVP' }).click();
    await expect(card.getByRole('button', { name: 'GOING ✓' })).toBeVisible();

    // 3. Edit event
    await card.getByRole('button', { name: 'Edit event' }).click();
    await page.getByPlaceholder('Event title *').fill(updatedTitle);
    await page.getByRole('button', { name: 'Save Changes' }).click();
    await expect(page.getByText(updatedTitle)).toBeVisible({ timeout: 10_000 });

    // 4. Delete synthetic event (clean up!)
    const updatedCard = page.locator('article', { hasText: updatedTitle });
    await updatedCard.getByRole('button', { name: 'Delete event' }).click();
    await page.getByRole('button', { name: 'Delete', exact: true }).click();
    await expect(page.getByText(updatedTitle)).toBeHidden({ timeout: 10_000 });

    expect(pageErrors).toEqual([]);
  });
});
