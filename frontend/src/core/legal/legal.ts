/**
 * Facts the Terms and Privacy policy pages share. When the text changes in a way players must
 * agree to again, update LAST_UPDATED here and `legal/LegalTerms.VERSION` in the backend (the same
 * date, as YYYY-MM-DD): every account then sees the "Please accept" dialog once.
 */

/** Shown as "Last updated" on both pages. */
export const LEGAL_LAST_UPDATED = 'December 11, 2026';

/** The youngest age allowed to play. */
export const MINIMUM_AGE = 18;

/** Who runs the site (the data controller under the GDPR). */
export const OPERATOR_NAME = 'Sanath Upadhya';

/**
 * Where players send questions and privacy requests. Not decided yet: while null, the pages say
 * the address is coming soon. Set it to a real address before launch.
 */
export const CONTACT_EMAIL: string | null = null;
