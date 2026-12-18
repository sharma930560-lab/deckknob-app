/**
 * DJ Course Configuration
 * Centralized, maintainable source of truth for DJ Training Course details,
 * WhatsApp enquiry, lead statuses, and input validation.
 */

export const DJ_COURSE_CONFIG = {
  // Course identity & details
  courseTitle: "DJ Training Course",
  duration: "5 Months",
  packagePriceDisplay: "₹1,00,000",
  packageHighlight: "₹1,00,000 | 5 Months",
  
  // Headings & supporting copy (exact text per specifications)
  primaryHeading: "Learn DJing. Build Your Sound.",
  supportingText: "Interested in learning DJing? Explore the DJ training course and contact us directly for course, class, and admission information.",
  
  enquiryHeading: "Interested in Joining?",
  enquiryDescription: "Contact us directly on WhatsApp for course syllabus, class schedule, admission details, and other questions.",
  
  // Contact details
  contactPhoneDisplay: "+91 7011181219",
  whatsappNumber: "917011181219",
  
  // Exact default pre-filled enquiry message
  whatsappMessage: `Hi! I'm interested in learning DJing and joining your DJ classes. Please share the course syllabus, class schedule, and admission details.\n\nI understand the course package is ₹1,00,000 for 5 months. I'd like to know more.`,
  
  // SEO metadata
  seo: {
    title: "DJ Training Course — Learn DJing. Build Your Sound | DECKKNOB",
    metaDescription: "Interested in learning DJing? Explore the DJ training course at DECKKNOB (₹1,00,000 | 5 Months) and contact us directly on WhatsApp for syllabus, schedule, and admission details."
  }
};

/**
 * Standard admission lead statuses
 */
export const ADMISSION_STATUSES = {
  NEW: { id: 'NEW', label: 'New', color: 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30' },
  CONTACTED: { id: 'CONTACTED', label: 'Contacted', color: 'bg-blue-500/10 text-blue-400 border-blue-500/30' },
  FOLLOW_UP_REQUIRED: { id: 'FOLLOW_UP_REQUIRED', label: 'Follow-Up Required', color: 'bg-amber-500/10 text-amber-400 border-amber-500/30' },
  INTERESTED: { id: 'INTERESTED', label: 'Interested', color: 'bg-purple-500/10 text-purple-400 border-purple-500/30' },
  ADMISSION_CONFIRMED: { id: 'ADMISSION_CONFIRMED', label: 'Admission Confirmed', color: 'bg-[#DFE104]/10 text-[#DFE104] border-[#DFE104]/30' },
  NOT_INTERESTED: { id: 'NOT_INTERESTED', label: 'Not Interested', color: 'bg-zinc-500/10 text-zinc-400 border-zinc-500/30' },
  CLOSED: { id: 'CLOSED', label: 'Closed', color: 'bg-red-500/10 text-red-400 border-red-500/30' }
};

/**
 * Validates and sanitizes Indian mobile numbers.
 * Supports raw 10 digits, +91, 91, or leading 0.
 * Returns { isValid: boolean, normalized: string (10 digits), formatted: string (+91 ...), error?: string }
 */
export function validateIndianMobile(rawInput) {
  if (!rawInput || typeof rawInput !== 'string') {
    return { isValid: false, normalized: '', formatted: '', error: 'WhatsApp number is required' };
  }
  
  // Remove spaces, hyphens, parentheses
  let cleaned = rawInput.trim().replace(/[\s\-()]/g, '');
  
  // Strip leading +91, 91, or 0
  if (cleaned.startsWith('+91')) {
    cleaned = cleaned.slice(3);
  } else if (cleaned.startsWith('91') && cleaned.length === 12) {
    cleaned = cleaned.slice(2);
  } else if (cleaned.startsWith('0') && cleaned.length === 11) {
    cleaned = cleaned.slice(1);
  }
  
  // Valid Indian mobile: exactly 10 digits starting with 6, 7, 8, or 9
  const indianMobileRegex = /^[6-9]\d{9}$/;
  if (!indianMobileRegex.test(cleaned)) {
    return {
      isValid: false,
      normalized: cleaned,
      formatted: rawInput,
      error: 'Please enter a valid 10-digit Indian mobile number (starting with 6, 7, 8, or 9)'
    };
  }
  
  return {
    isValid: true,
    normalized: cleaned,
    formatted: `+91 ${cleaned.slice(0, 5)} ${cleaned.slice(5)}`,
    fullInternational: `91${cleaned}`
  };
}

/**
 * Generates the personalized WhatsApp admission message.
 * Follows exact required message template:
 * 
 * Hi! I'm interested in joining the DJ Training Course.
 * 
 * Name: [Student Name]
 * WhatsApp: [Student Number]
 * Course Package: ₹1,00,000
 * Duration: 5 Months
 * 
 * Please share the course syllabus, class schedule, admission process, and available details.
 */
export function generatePersonalizedWhatsAppMessage({ fullName, whatsappNumber }) {
  const cleanName = fullName?.trim() || 'Prospective Student';
  const cleanNumber = whatsappNumber?.trim() || '';
  
  return `Hi! I'm interested in joining the DJ Training Course.\n\nName: ${cleanName}\nWhatsApp: ${cleanNumber}\nCourse Package: ${DJ_COURSE_CONFIG.packagePriceDisplay}\nDuration: ${DJ_COURSE_CONFIG.duration}\n\nPlease share the course syllabus, class schedule, admission process, and available details.`;
}

/**
 * Returns the sanitized, URL-encoded WhatsApp enquiry link.
 * Opens WhatsApp on mobile or WhatsApp Web on desktop with pre-filled enquiry message.
 */
export function getWhatsAppEnquiryUrl(customMessage = DJ_COURSE_CONFIG.whatsappMessage) {
  const encodedText = encodeURIComponent(customMessage);
  return `https://wa.me/${DJ_COURSE_CONFIG.whatsappNumber}?text=${encodedText}`;
}

/**
 * Returns a personalized WhatsApp URL for a student's submission.
 */
export function getPersonalizedWhatsAppEnquiryUrl(studentData) {
  const message = generatePersonalizedWhatsAppMessage(studentData);
  return getWhatsAppEnquiryUrl(message);
}
