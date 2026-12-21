npm install firebase

// Import the functions you need from the SDKs you need
import { initializeApp } from "firebase/app";
import { getAnalytics } from "firebase/analytics";
// TODO: Add SDKs for Firebase products that you want to use
// https://firebase.google.com/docs/web/setup#available-libraries

// Your web app's Firebase configuration
// For Firebase JS SDK v7.20.0 and later, measurementId is optional
const firebaseConfig = {
  apiKey: "AIzaSyCcn1pP9rDzCNjDJDD01G542hnk88Odrgc",
  authDomain: "musicverse-app.firebaseapp.com",
  projectId: "musicverse-app",
  storageBucket: "musicverse-app.firebasestorage.app",
  messagingSenderId: "841689535787",
  appId: "1:841689535787:web:33c2224c0cf4dd4bc1a16e",
  measurementId: "G-M4BWV9WH09"
};

// Initialize Firebase
const app = initializeApp(firebaseConfig);
const analytics = getAnalytics(app);