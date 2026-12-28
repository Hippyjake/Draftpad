import { initializeApp, type FirebaseApp } from 'firebase/app';
import {
  GoogleAuthProvider,
  getAuth,
  onAuthStateChanged,
  signInWithPopup,
  signOut,
  type Auth,
  type User,
} from 'firebase/auth';
import { getFirestore, type Firestore } from 'firebase/firestore';

export const DEFAULT_PROJECT_ID = 'gen-lang-client-0449444101';
export const DEFAULT_DATABASE_ID = 'ai-studio-android-draftpad-8563ab37-0ed9-474b-89ed-7839d6dd06e8';

const firebaseConfig = {
  apiKey: import.meta.env.VITE_FIREBASE_API_KEY?.trim() || '',
  authDomain:
    import.meta.env.VITE_FIREBASE_AUTH_DOMAIN?.trim() || `${DEFAULT_PROJECT_ID}.firebaseapp.com`,
  projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID?.trim() || DEFAULT_PROJECT_ID,
  storageBucket: import.meta.env.VITE_FIREBASE_STORAGE_BUCKET?.trim() || undefined,
  messagingSenderId: import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID?.trim() || undefined,
  appId: import.meta.env.VITE_FIREBASE_APP_ID?.trim() || '',
};

const databaseId = import.meta.env.VITE_FIREBASE_DATABASE_ID?.trim() || DEFAULT_DATABASE_ID;

export const isFirebaseConfigured = Boolean(firebaseConfig.apiKey && firebaseConfig.appId);

let appInstance: FirebaseApp | null = null;
let authInstance: Auth | null = null;
let dbInstance: Firestore | null = null;

function ensureInitialized(): { app: FirebaseApp; auth: Auth; db: Firestore } | null {
  if (!isFirebaseConfigured) return null;
  if (!appInstance) {
    appInstance = initializeApp(firebaseConfig);
    authInstance = getAuth(appInstance);
    dbInstance = getFirestore(appInstance, databaseId);
  }
  return { app: appInstance, auth: authInstance!, db: dbInstance! };
}

export function getFirebaseDb(): Firestore | null {
  return ensureInitialized()?.db ?? null;
}

export function getCurrentUser(): User | null {
  return ensureInitialized()?.auth.currentUser ?? null;
}

export function subscribeToAuth(callback: (user: User | null) => void): () => void {
  const init = ensureInitialized();
  if (!init) {
    callback(null);
    return () => {};
  }
  return onAuthStateChanged(init.auth, callback);
}

export async function signInWithGoogle(): Promise<User> {
  const init = ensureInitialized();
  if (!init) {
    throw new Error('Firebase Web config is missing. Copy .env.example to .env.local first.');
  }
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: 'select_account' });
  const cred = await signInWithPopup(init.auth, provider);
  return cred.user;
}

export async function signOutGoogle(): Promise<void> {
  const init = ensureInitialized();
  if (!init) return;
  await signOut(init.auth);
}

export { databaseId, DEFAULT_PROJECT_ID as projectId };
