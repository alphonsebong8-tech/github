# Podcasts

Lecteur Android réservé aux podcasts téléchargés. Il les retire du stockage partagé du téléphone, là où
les lecteurs de musique vont chercher leurs titres, et les range dans son espace privé.

## Principe

1. L'utilisateur choisit ses podcasts dans l'index audio d'Android (MediaStore), le même que celui des
   lecteurs de musique.
2. Chaque fichier est copié dans le stockage interne de l'application, puis relu et comparé (SHA-256).
3. Android demande l'autorisation de supprimer les originaux. Seuls figurent dans la demande ceux dont la
   copie privée est entière.

Si l'autorisation est refusée, ou si l'application est fermée avant cette étape, l'accueil le signale et
propose de recommencer.

« Déplacer hors de l'application » fait le chemin inverse, vers le dossier `Podcasts/`.

## Choix à connaître avant de modifier le code

- **Aucun accès à Internet.** La permission est retirée du manifeste, même si une bibliothèque la demande.
- **Pas de `MediaButtonReceiver`.** Une fois le service de lecture arrêté, le bouton d'un casque ne peut pas
  relancer un podcast à la place de la musique.
- **`MediaSessionService` obligatoire.** Android 17 rend muette, sans erreur, une application qui joue du son
  hors écran sans service de premier plan `mediaPlayback`.
- **Un fichier privé inconnu de la base n'est jamais supprimé.** C'est peut-être le seul exemplaire : il est
  réinscrit dans la bibliothèque au démarrage.
- **Les titres aux accents douteux sont relus dans le fichier** (`Tags.kt`). L'index d'Android déchiffre mal
  certaines étiquettes UTF-16 : « Épictète » y devient « Épictčte ».
- **Interface ordinaire, à dessein.** Police et couleur du téléphone, pochettes contenues dans les fichiers,
  aucun décor.

## Organisation

| Dossier | Contenu |
| --- | --- |
| `data/` | épisodes, base SQLite, pochettes, règles de nommage et d'ordre |
| `isolate/` | lecture de MediaStore, copie vérifiée, suppression, restitution |
| `play/` | service de lecture Media3, minuterie, lien avec l'écran |
| `ui/` | écrans Compose |

## Compiler

JDK 17 ou plus récent, SDK Android 37.1, Gradle 9.9.

```
gradle :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
```

La signature se règle dans `keystore.properties`, à la racine, jamais versionné :

```
storeFile=/chemin/vers/podcasts.keystore
storePassword=…
keyAlias=podcasts
keyPassword=…
```

Android n'accepte une mise à jour que si elle est signée avec la même clé que la version installée. Avec une
autre clé, il faut désinstaller l'application, donc perdre les épisodes qui n'en ont pas été sortis.

## Licence des éléments inclus

Icônes Material Symbols : Apache 2.0, texte dans `licences/`.
