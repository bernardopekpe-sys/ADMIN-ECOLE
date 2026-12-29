# GLORIA Collecte — application Android

Cette application s'installe sur un téléphone Android. La personne l'ouvre, autorise **une seule fois** l'accès aux photos, et l'application envoie automatiquement les photos et vidéos du téléphone à GLORIA. Vous les retrouvez ensuite dans GLORIA pour choisir ce que vous gardez.

> **iPhone :** non pris en charge (Apple interdit d'installer une application hors de l'App Store).

---

## 1. Dans Supabase + GLORIA (une fois)

1. Dans **Supabase**, ouvrez le SQL Editor et exécutez le fichier `COLLECTE_PHOTOS.sql`. (Netlify n'est pas nécessaire : vous pouvez garder votre `index.html` en local.)
2. Ouvrez GLORIA (en local), allez dans **Élèves → 📥 Collecte des téléphones → Nouvelle collecte**, donnez un titre, créez-la.
3. Cliquez sur **Code** et **copiez le code** (longue suite de lettres et chiffres).

## 2. Déposer le projet sur GitHub (une fois)

Ce projet va dans **son propre sous-dossier** `collecte-android`, à côté de votre projet existant — il ne touche à rien d'autre.

1. Décompressez le zip : vous obtenez un dossier **collecte-android** et un dossier **.github**.
2. Sur la page **Code** de votre dépôt, bouton **Add file → Upload files**.
3. Glissez **les deux dossiers** `collecte-android` et `.github` dans la zone d'upload, puis **Commit changes** sur `main`.
4. Ouvrez **`collecte-android/collecte_token.txt`** sur GitHub (crayon ✏️), collez le code copié à l'étape 1, **Commit changes**.

Dès ce commit, GitHub fabrique l'APK tout seul.

## 3. Récupérer l'APK

1. Onglet **Actions** : attendez le vert (quelques minutes).
2. L'application est dans **Releases** (à droite de la page Code), fichier **GLORIA-Collecte.apk**.
3. Copiez le **lien de ce fichier .apk** : c'est lui que vous envoyez par WhatsApp.

## 4. Sur chaque téléphone

1. Ouvrir le lien, **télécharger** l'APK.
2. L'installer (Android demande une fois d'**autoriser l'installation depuis cette source** : accepter).
3. Ouvrir l'application, toucher **« Autoriser et envoyer »**, accepter l'accès aux photos.
4. L'envoi se fait tout seul. À chaque réouverture, seules les **nouvelles** photos partent.

## 5. Récupérer les fichiers

Dans GLORIA : **Élèves → 📥 Collecte des téléphones → Voir**.

---

### Notes
- Les fichiers de plus d'environ 19 Mo (longues vidéos) sont ignorés.
- APK en version « debug » : parfaite pour l'installation directe, pas pour le magasin Google Play.
- Changer de collecte plus tard : modifiez `collecte_token.txt` avec un nouveau code et commitez ; un nouvel APK est fabriqué.
