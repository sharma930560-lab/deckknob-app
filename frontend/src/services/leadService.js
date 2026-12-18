/**
 * Lead Management Service
 * Handles creation, retrieval, status progression, and note tracking for
 * DJ Course admission enquiries.
 * 
 * Implements a dual-tier persistence model:
 * 1. Cloud Firestore collection 'admission_enquiries' (authoritative server persistence)
 * 2. Local device cache ('deckknob_admission_leads_cache') with explicit sync tracking
 * 
 * Clearly distinguishes between 'synced' (stored in Firestore cloud) and 
 * 'pending_sync' (stored in local device cache only). Never misleads users.
 */

import { 
  collection, 
  addDoc, 
  getDocs, 
  doc, 
  updateDoc, 
  query, 
  orderBy, 
  serverTimestamp 
} from 'firebase/firestore';
import { db } from '../config/firebase.js';
import { 
  DJ_COURSE_CONFIG, 
  ADMISSION_STATUSES, 
  validateIndianMobile 
} from '../config/djCourseConfig.js';

const COLLECTION_NAME = 'admission_enquiries';
const LOCAL_STORAGE_KEY = 'deckknob_admission_leads_cache';
const SUBMISSION_COOLDOWN_MS = 20000; // 20-second client abuse rate limiter

function getLocalLeads() {
  try {
    const raw = localStorage.getItem(LOCAL_STORAGE_KEY);
    return raw ? JSON.parse(raw) : [];
  } catch (err) {
    console.warn('Unable to access localStorage for leads cache:', err);
    return [];
  }
}

function saveLocalLeads(leads) {
  try {
    localStorage.setItem(LOCAL_STORAGE_KEY, JSON.stringify(leads));
  } catch (err) {
    console.warn('Unable to persist leads to localStorage:', err);
  }
}

export const leadService = {
  /**
   * Creates a new admission enquiry lead.
   * Validates all fields, prepares record, attempts write to Firestore,
   * and tracks explicit syncStatus.
   */
  async createLead({
    fullName,
    whatsappNumber,
    email = '',
    preferredContactMethod = 'WhatsApp',
    enquiryMessage = '',
    consentAccepted
  }) {
    // 1. Abuse protection: Cooldown check
    try {
      const lastSubTime = sessionStorage.getItem('deckknob_last_lead_submission');
      if (lastSubTime) {
        const diff = Date.now() - parseInt(lastSubTime, 10);
        if (diff < SUBMISSION_COOLDOWN_MS) {
          const remainingSecs = Math.ceil((SUBMISSION_COOLDOWN_MS - diff) / 1000);
          throw new Error(`Please wait ${remainingSecs} seconds before submitting another enquiry.`);
        }
      }
    } catch (e) {
      if (e.message.includes('Please wait')) throw e;
    }

    // 2. Strict Input Validation
    if (!fullName || typeof fullName !== 'string' || fullName.trim().length < 2) {
      throw new Error('Please enter a valid full name (minimum 2 characters).');
    }

    if (fullName.trim().length > 100) {
      throw new Error('Full name cannot exceed 100 characters.');
    }

    const phoneValidation = validateIndianMobile(whatsappNumber);
    if (!phoneValidation.isValid) {
      throw new Error(phoneValidation.error || 'Please enter a valid 10-digit Indian WhatsApp number.');
    }

    if (!consentAccepted) {
      throw new Error('Please confirm your consent to be contacted regarding admission details.');
    }

    const trimmedEmail = email ? email.trim().toLowerCase() : '';
    if (trimmedEmail) {
      if (trimmedEmail.length > 100 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
        throw new Error('Please enter a valid email address (e.g. name@domain.com), or leave it blank.');
      }
    }

    const trimmedMessage = enquiryMessage ? enquiryMessage.trim().slice(0, 500) : '';

    // 3. Prepare standardized payload matching Firestore rules schema exactly
    const clientTimestamp = new Date().toISOString();
    const firestorePayload = {
      fullName: fullName.trim(),
      whatsappNumber: phoneValidation.formatted,
      whatsappNumberRaw: phoneValidation.fullInternational,
      email: trimmedEmail,
      preferredContactMethod: preferredContactMethod === 'Phone' ? 'Phone' : 'WhatsApp',
      enquiryMessage: trimmedMessage,
      courseName: DJ_COURSE_CONFIG.courseTitle,
      courseDuration: DJ_COURSE_CONFIG.duration,
      coursePrice: DJ_COURSE_CONFIG.packagePriceDisplay,
      enquiryStatus: ADMISSION_STATUSES.NEW.id,
      consentAccepted: true,
      consentTimestamp: clientTimestamp,
      createdAtClient: clientTimestamp,
      updatedAtClient: clientTimestamp
    };

    let firestoreId = null;
    let syncError = null;

    // 4. Attempt Firestore persistence
    try {
      const docRef = await addDoc(collection(db, COLLECTION_NAME), {
        ...firestorePayload,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      });
      firestoreId = docRef.id;
    } catch (firestoreError) {
      syncError = firestoreError?.message || 'Firestore rules pending or offline';
      console.info('Firestore write pending or restricted (rules gate active):', syncError);
    }

    const finalLead = {
      ...firestorePayload,
      leadId: firestoreId || `local_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
      persistedToFirestore: !!firestoreId,
      syncStatus: firestoreId ? 'synced' : 'pending_sync',
      lastSyncError: syncError,
      syncAttempts: firestoreId ? 1 : 0
    };

    // 5. Update local cache (with deduplication)
    const existing = getLocalLeads();
    const isDuplicate = existing.some(
      l => l.whatsappNumber === finalLead.whatsappNumber && 
      (Date.now() - new Date(l.createdAtClient).getTime() < 30000)
    );

    if (!isDuplicate) {
      existing.unshift(finalLead);
      saveLocalLeads(existing);
    }

    // Set cooldown timestamp in session
    try {
      sessionStorage.setItem('deckknob_last_lead_submission', Date.now().toString());
    } catch {
      // Ignore if session storage unavailable
    }

    return finalLead;
  },

  /**
   * Safely retries syncing any pending leads to Firestore.
   */
  async syncPendingLeads() {
    const localLeads = getLocalLeads();
    const pending = localLeads.filter(l => l.syncStatus === 'pending_sync');
    if (pending.length === 0) return { attempted: 0, synced: 0 };

    let syncedCount = 0;
    const updated = await Promise.all(localLeads.map(async (lead) => {
      if (lead.syncStatus !== 'pending_sync') return lead;

      try {
        const docRef = await addDoc(collection(db, COLLECTION_NAME), {
          fullName: lead.fullName,
          whatsappNumber: lead.whatsappNumber,
          whatsappNumberRaw: lead.whatsappNumberRaw,
          email: lead.email || '',
          preferredContactMethod: lead.preferredContactMethod || 'WhatsApp',
          enquiryMessage: lead.enquiryMessage || '',
          courseName: lead.courseName,
          courseDuration: lead.courseDuration,
          coursePrice: lead.coursePrice,
          enquiryStatus: lead.enquiryStatus,
          consentAccepted: true,
          consentTimestamp: lead.consentTimestamp,
          createdAtClient: lead.createdAtClient,
          updatedAtClient: new Date().toISOString(),
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp()
        });

        syncedCount++;
        return {
          ...lead,
          leadId: docRef.id,
          persistedToFirestore: true,
          syncStatus: 'synced',
          lastSyncError: null,
          syncAttempts: (lead.syncAttempts || 0) + 1
        };
      } catch (err) {
        return {
          ...lead,
          lastSyncError: err.message,
          syncAttempts: (lead.syncAttempts || 0) + 1
        };
      }
    }));

    saveLocalLeads(updated);
    return { attempted: pending.length, synced: syncedCount };
  },

  /**
   * Fetches all admission leads for the admin dashboard.
   * Merges Firestore records with local cache, maintaining explicit sync tags.
   */
  async getLeads() {
    const localLeads = getLocalLeads();
    const leadsMap = new Map();

    // Add local leads first (tagged with their true syncStatus)
    localLeads.forEach(lead => {
      leadsMap.set(lead.leadId, lead);
    });

    try {
      const q = query(collection(db, COLLECTION_NAME), orderBy('createdAt', 'desc'));
      const snapshot = await getDocs(q);
      
      snapshot.forEach(docSnap => {
        const data = docSnap.data();
        const leadObj = {
          ...data,
          leadId: docSnap.id,
          persistedToFirestore: true,
          syncStatus: 'synced',
          createdAtClient: data.createdAt?.toDate ? data.createdAt.toDate().toISOString() : data.createdAtClient
        };
        leadsMap.set(docSnap.id, leadObj);
      });
    } catch (err) {
      console.info('Firestore leads fetch bypassed (cloud rules gate active):', err?.message);
    }

    const combined = Array.from(leadsMap.values());
    combined.sort((a, b) => {
      const timeA = new Date(a.createdAtClient || 0).getTime();
      const timeB = new Date(b.createdAtClient || 0).getTime();
      return timeB - timeA;
    });

    return combined;
  },

  /**
   * Updates lead status, internal notes, or follow-up date.
   */
  async updateLead(leadId, updates) {
    if (!leadId) throw new Error('Lead ID required');

    const sanitizedUpdates = {
      ...updates,
      updatedAtClient: new Date().toISOString()
    };

    if (!leadId.startsWith('local_')) {
      try {
        const leadRef = doc(db, COLLECTION_NAME, leadId);
        await updateDoc(leadRef, {
          ...updates,
          updatedAt: serverTimestamp()
        });
      } catch (err) {
        console.warn('Firestore lead update error:', err?.message);
      }
    }

    const localLeads = getLocalLeads();
    const updatedLocal = localLeads.map(l => {
      if (l.leadId === leadId) {
        return { ...l, ...sanitizedUpdates };
      }
      return l;
    });
    saveLocalLeads(updatedLocal);

    return { leadId, ...sanitizedUpdates };
  },

  /**
   * Computes aggregate metrics for admin overview.
   */
  computeMetrics(leads = []) {
    const metrics = {
      total: leads.length,
      syncedCount: leads.filter(l => l.syncStatus === 'synced').length,
      pendingSyncCount: leads.filter(l => l.syncStatus === 'pending_sync').length,
      newCount: 0,
      contacted: 0,
      followUpRequired: 0,
      interested: 0,
      confirmed: 0,
      closed: 0
    };

    leads.forEach(lead => {
      switch (lead.enquiryStatus) {
        case ADMISSION_STATUSES.NEW.id:
          metrics.newCount++;
          break;
        case ADMISSION_STATUSES.CONTACTED.id:
          metrics.contacted++;
          break;
        case ADMISSION_STATUSES.FOLLOW_UP_REQUIRED.id:
          metrics.followUpRequired++;
          break;
        case ADMISSION_STATUSES.INTERESTED.id:
          metrics.interested++;
          break;
        case ADMISSION_STATUSES.ADMISSION_CONFIRMED.id:
          metrics.confirmed++;
          break;
        case ADMISSION_STATUSES.CLOSED.id:
        case ADMISSION_STATUSES.NOT_INTERESTED.id:
          metrics.closed++;
          break;
        default:
          break;
      }
    });

    return metrics;
  }
};
