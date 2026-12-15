"""Génère les schémas d'architecture (SVG) de la Petite Maison de l'Épouvante.

Usage : python docs/schemas/generer.py
Sorties : docs/images/architecture-cible.svg, docs/images/architecture-technique.svg
Rendu PNG (soutenance) : docs/schemas/rendre.ps1

Direction visuelle : fanzine imprimé en risographie (origine de l'entreprise).
Papier gris os, deux encres : bordeaux = sécurité, sarcelle = données et événements.
Signature : l'ombre décalée de chaque carte, dans l'encre de son rôle (« repérage raté »).
"""
from html import escape
from pathlib import Path

SORTIE = Path(__file__).resolve().parent.parent / "images"

C = {
    "papier": "#E9E6DF",
    "carte": "#F7F5F0",
    "panneau": "#DFDBD2",
    "encre": "#1C1A1F",
    "bordeaux": "#9B1D30",
    "sarcelle": "#0F7C80",
    "graphite": "#6B6670",
    "neutre": "#B9B3AA",
}

POLICES = (
    "@import url('https://fonts.googleapis.com/css2?"
    "family=Bricolage+Grotesque:opsz,wght@12..96,500;12..96,700;12..96,800"
    "&family=IBM+Plex+Mono:wght@400;500&family=IBM+Plex+Sans:wght@400;500;600"
    "&family=Special+Elite&display=swap');"
)

STYLE = f"""
{POLICES}
.titre {{ font-family: 'Bricolage Grotesque', 'Segoe UI', sans-serif; font-weight: 800; font-size: 46px; fill: {C['encre']}; letter-spacing: -0.5px; }}
.surtitre {{ font-family: 'Special Elite', 'Courier New', monospace; font-size: 19px; fill: {C['bordeaux']}; }}
.soustitre {{ font-family: 'IBM Plex Sans', 'Segoe UI', sans-serif; font-size: 19px; fill: {C['graphite']}; }}
.ct {{ font-family: 'Bricolage Grotesque', 'Segoe UI', sans-serif; font-weight: 700; font-size: 21px; fill: {C['encre']}; }}
.cts {{ font-family: 'Bricolage Grotesque', 'Segoe UI', sans-serif; font-weight: 700; font-size: 19px; fill: {C['encre']}; }}
.ct-futur {{ font-family: 'Bricolage Grotesque', 'Segoe UI', sans-serif; font-weight: 500; font-size: 19px; fill: {C['graphite']}; }}
.cl {{ font-family: 'IBM Plex Mono', Consolas, monospace; font-size: 13.5px; fill: {C['graphite']}; }}
.cs {{ font-family: 'IBM Plex Sans', 'Segoe UI', sans-serif; font-size: 15px; fill: {C['graphite']}; }}
.ns {{ font-family: 'Special Elite', 'Courier New', monospace; font-size: 16px; fill: {C['encre']}; }}
.note {{ font-family: 'Special Elite', 'Courier New', monospace; font-size: 16px; fill: {C['graphite']}; }}
.fl {{ font-family: 'IBM Plex Mono', Consolas, monospace; font-size: 13px; font-weight: 500;
       paint-order: stroke; stroke: {C['papier']}; stroke-width: 6px; stroke-linejoin: round; }}
.leg {{ font-family: 'IBM Plex Sans', 'Segoe UI', sans-serif; font-size: 15px; fill: {C['encre']}; }}
.acteur {{ font-family: 'Bricolage Grotesque', 'Segoe UI', sans-serif; font-weight: 700; font-size: 18px; fill: {C['encre']}; }}
.tampon {{ font-family: 'Special Elite', 'Courier New', monospace; font-size: 15px; fill: {C['bordeaux']}; }}
"""


class Schema:
    def __init__(self, largeur=1920, hauteur=1080):
        self.l, self.h = largeur, hauteur
        self.couches = {"panneau": [], "fleche": [], "carte": [], "texte": []}

    def _a(self, couche, s):
        self.couches[couche].append(s)

    # --- Texte -----------------------------------------------------------------
    def texte(self, x, y, t, cls, ancre="start", couleur=None, couche="texte", rot=None):
        fill = f' style="fill:{couleur}"' if couleur else ""
        tr = f' transform="rotate({rot} {x} {y})"' if rot else ""
        self._a(couche, f'<text x="{x}" y="{y}" class="{cls}" text-anchor="{ancre}"{fill}{tr}>{escape(t)}</text>')

    # --- Panneaux (namespaces, groupes) ------------------------------------------
    def panneau(self, x, y, l, h, etiquette, couleur=None, tirets="6 5", fond=True):
        trait = couleur or C["encre"]
        remplissage = C["panneau"] if fond else "none"
        self._a("panneau", f'<rect x="{x}" y="{y}" width="{l}" height="{h}" rx="4" fill="{remplissage}" '
                           f'stroke="{trait}" stroke-width="1.4" stroke-dasharray="{tirets}"/>')
        if etiquette:
            largeur = 9.2 * len(etiquette) + 18
            self._a("panneau", f'<rect x="{x + 14}" y="{y - 11}" width="{largeur}" height="22" fill="{C["papier"]}"/>')
            self.texte(x + 23, y + 5, etiquette, "ns", couleur=couleur, couche="panneau")

    # --- Cartes --------------------------------------------------------------------
    def carte(self, x, y, l, h, titre, lignes=(), role="neutre", tampon=None, titre2=None, pas=20, cls="ct"):
        ombre = C[role]
        self._a("carte", f'<rect x="{x + 7}" y="{y + 7}" width="{l}" height="{h}" rx="3" fill="{ombre}"/>')
        self._a("carte", f'<rect x="{x}" y="{y}" width="{l}" height="{h}" rx="3" fill="{C["carte"]}" '
                         f'stroke="{C["encre"]}" stroke-width="1.6"/>')
        ty = y + 32
        self.texte(x + 16, ty, titre, cls, couche="carte")
        if titre2:
            ty += 24
            self.texte(x + 16, ty, titre2, "ct", couche="carte")
        for i, ligne in enumerate(lignes):
            self.texte(x + 16, ty + 24 + i * pas, ligne, "cl", couche="carte")
        if tampon:
            self.tampon(x + l - 12, y + 26, tampon)

    def carte_future(self, x, y, l, h, titre, version):
        self._a("carte", f'<rect x="{x}" y="{y}" width="{l}" height="{h}" rx="3" fill="none" '
                         f'stroke="{C["graphite"]}" stroke-width="1.4" stroke-dasharray="5 4"/>')
        self.texte(x + 16, y + h / 2 + 7, titre, "ct-futur", couche="carte")
        self.texte(x + l - 14, y + h / 2 + 6, version, "tampon", ancre="end", couleur=C["graphite"], couche="carte")

    def tampon(self, x_droite, y, t):
        largeur = 9 * len(t) + 16
        x = x_droite - largeur
        self._a("texte", f'<g transform="rotate(-4 {x + largeur / 2} {y})">'
                         f'<rect x="{x}" y="{y - 16}" width="{largeur}" height="23" rx="2" fill="none" '
                         f'stroke="{C["bordeaux"]}" stroke-width="1.6"/>'
                         f'<text x="{x + largeur / 2}" y="{y + 1}" class="tampon" text-anchor="middle">{escape(t)}</text></g>')

    def base(self, x, y, l, h, titre, ligne=None, role="sarcelle"):
        """Cylindre (base de données)."""
        e = 12  # demi-hauteur de l'ellipse

        def cyl(dx, dy, fill, stroke):
            x0, y0 = x + dx, y + dy
            corps = (f'M{x0},{y0 + e} L{x0},{y0 + h - e} A{l / 2},{e} 0 0 0 {x0 + l},{y0 + h - e} '
                     f'L{x0 + l},{y0 + e} A{l / 2},{e} 0 0 0 {x0},{y0 + e} Z')
            s = f'<path d="{corps}" fill="{fill}" stroke="{stroke}" stroke-width="1.6"/>'
            s += (f'<ellipse cx="{x0 + l / 2}" cy="{y0 + e}" rx="{l / 2}" ry="{e}" fill="{fill}" '
                  f'stroke="{stroke}" stroke-width="1.6"/>')
            return s

        self._a("carte", cyl(7, 7, C[role], C[role]))
        self._a("carte", cyl(0, 0, C["carte"], C["encre"]))
        self.texte(x + 16, y + e + 34, titre, "ct", couche="carte")
        if ligne:
            self.texte(x + 16, y + e + 56, ligne, "cl", couche="carte")

    def personne(self, cx, cy, nom, detail):
        self._a("carte", f'<circle cx="{cx}" cy="{cy - 22}" r="13" fill="{C["carte"]}" stroke="{C["encre"]}" stroke-width="1.8"/>'
                         f'<path d="M{cx - 24},{cy + 22} C{cx - 24},{cy - 4} {cx + 24},{cy - 4} {cx + 24},{cy + 22} Z" '
                         f'fill="{C["carte"]}" stroke="{C["encre"]}" stroke-width="1.8"/>')
        self.texte(cx, cy + 48, nom, "acteur", ancre="middle")
        self.texte(cx, cy + 68, detail, "cs", ancre="middle")

    # --- Flèches -------------------------------------------------------------------
    def fleche(self, points, role="encre", tirets=False, label=None, pos=None, ancre="middle", epaisseur=2.2, double=False):
        couleur = C[role]
        d = "M" + " L".join(f"{x},{y}" for x, y in points)
        dash = ' stroke-dasharray="7 5"' if tirets else ""
        debut = f' marker-start="url(#d-{role})"' if double else ""
        self._a("fleche", f'<path d="{d}" fill="none" stroke="{C["papier"]}" stroke-width="9" stroke-linejoin="round"/>')
        self._a("fleche", f'<path d="{d}" fill="none" stroke="{couleur}" stroke-width="{epaisseur}" '
                          f'stroke-linejoin="round"{dash} marker-end="url(#f-{role})"{debut}/>')
        if label:
            lignes = label if isinstance(label, (list, tuple)) else [label]
            for i, t in enumerate(lignes):
                self.texte(pos[0], pos[1] + i * 16, t, "fl", ancre=ancre, couleur=couleur)

    # --- En-tête et légende ----------------------------------------------------------
    def entete(self, surtitre, titre, soustitre):
        self.texte(40, 62, surtitre, "surtitre")
        self.texte(38, 116, titre, "titre")
        self.texte(40, 150, soustitre, "soustitre")

    def legende(self, x, y, entrees):
        for i, (role, tirets, t) in enumerate(entrees):
            col, lig = divmod(i, 2)
            ex, ey = x + col * 300, y + lig * 30
            dash = ' stroke-dasharray="7 5"' if tirets else ""
            self._a("texte", f'<line x1="{ex}" y1="{ey}" x2="{ex + 38}" y2="{ey}" stroke="{C[role]}" '
                             f'stroke-width="2.4"{dash} marker-end="url(#f-{role})"/>')
            self.texte(ex + 52, ey + 5, t, "leg")

    def svg(self):
        marqueurs = "".join(
            f'<marker id="f-{r}" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">'
            f'<path d="M0,0 L10,5 L0,10 Z" fill="{C[r]}"/></marker>'
            f'<marker id="d-{r}" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">'
            f'<path d="M0,0 L10,5 L0,10 Z" fill="{C[r]}"/></marker>'
            for r in ("encre", "bordeaux", "sarcelle", "graphite")
        )
        corps = "\n".join(s for c in ("panneau", "fleche", "carte", "texte") for s in self.couches[c])
        return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{self.l}" height="{self.h}" '
                f'viewBox="0 0 {self.l} {self.h}" font-family="Segoe UI, sans-serif">\n'
                f'<style><![CDATA[{STYLE}]]></style>\n<defs>{marqueurs}</defs>\n'
                f'<rect width="{self.l}" height="{self.h}" fill="{C["papier"]}"/>\n{corps}\n</svg>\n')


# =====================================================================================
# 1. Architecture technique du POC
# =====================================================================================
def architecture_technique():
    s = Schema()
    s.entete("La Petite Maison de l'Épouvante — dossier technique v1",
             "Architecture technique du POC",
             "Troc communautaire : publication d'une annonce, modération, notification des membres intéressés")
    s.legende(1290, 60, [
        ("bordeaux", False, "sécurité, identité, flux chiffrés"),
        ("encre", False, "appels applicatifs (HTTP)"),
        ("sarcelle", False, "données et événements"),
        ("graphite", True, "supervision et livraison"),
    ])
    s.texte(1290, 140, "Ombre des cartes : bordeaux = sécurité · sarcelle = données", "note")

    # Frontière de confiance : le cluster
    s.panneau(250, 192, 1630, 663, "frontière de confiance — cluster Kubernetes (Minikube en POC, hébergeur UE en cible)",
              couleur=C["bordeaux"], tirets="10 6", fond=False)
    s.texte(1862, 186, "NetworkPolicies : refus par défaut  ·  Kyverno : images signées, non-root", "fl",
            ancre="end", couleur=C["bordeaux"])

    # Namespaces
    s.panneau(460, 222, 890, 118, "ns identite")
    s.panneau(460, 366, 890, 474, "ns epouvante")
    s.panneau(1390, 222, 470, 420, "ns observabilite")
    s.panneau(1390, 668, 470, 172, "ns argocd")

    # Acteurs
    for cy, nom, det in ((410, "Visiteur", "catalogue public"), (575, "Membre", "troc, notifications"),
                         (740, "Modérateur", "file de modération")):
        s.personne(128, cy, nom, det)
    s.fleche([(212, 600), (270, 600)], "bordeaux", label=["HTTPS", ":443"], pos=(238, 568))
    s._a("fleche", f'<path d="M200,400 L212,400 L212,790 L200,790" fill="none" stroke="{C["bordeaux"]}" stroke-width="2.2"/>')

    # Ingress
    s.carte(272, 380, 130, 450, "Ingress", ["TLS 1.3", "cert-manager", "rate limiting", "HSTS · CSP", "routes /api/*"],
            role="bordeaux", titre2="Traefik", pas=22)
    s.texte(337, 812, "entrée unique", "note", ancre="middle")

    # Identité
    s.carte(795, 242, 520, 84, "Keycloak", ["OIDC · realm epouvante · rôles MEMBRE / MODERATEUR",
                                             "JWT signés RS256 · clés publiques (JWKS)"], role="bordeaux", pas=19)

    # Application
    s.carte(795, 398, 220, 104, "Frontend Angular", ["SPA · nginx non-root", "OIDC code + PKCE", "RGAA · i18n fr/en"],
            pas=19)
    s.carte(495, 548, 220, 104, "Service troc", ["Spring Boot 4 · Java 25", "annonces · modération", "resource server JWT"],
            pas=19)
    s.carte(795, 548, 220, 104, "Broker", ["sujet annonce.publiee", "livraison au moins 1 fois", "choix : KAFKA"],
            role="sarcelle", pas=19)
    s.carte(1095, 548, 220, 104, "Service notification", ["Spring Boot 4 · Java 25", "centres d'intérêt", "consommateur idempotent"],
            pas=19)
    s.base(495, 728, 220, 92, "PostgreSQL", "base troc · Flyway")
    s.base(1095, 728, 220, 92, "PostgreSQL", "base notification")

    # Note d'observabilité
    s.texte(1150, 384, "chaque service :", "note")
    s.texte(1150, 406, "traces OTLP", "note")
    s.texte(1150, 428, "/actuator/prometheus", "note")

    # Observabilité
    s.carte(1420, 252, 410, 76, "Prometheus", ["collecte des métriques · règles d'alerte"], pas=19)
    s.carte(1420, 344, 410, 76, "Collecteur OpenTelemetry", ["réception OTLP · :4317"], pas=19)
    s.carte(1420, 436, 410, 76, "Tempo", ["stockage des traces distribuées"], pas=19)
    s.carte(1420, 528, 410, 84, "Grafana", ["tableaux de bord SLO (indicateur I3)"], pas=19)

    # GitOps
    s.carte(1420, 700, 410, 104, "Argo CD", ["surveille k8s/ sur main", "synchronisation auto · self-heal"], pas=20)

    # Chaîne de livraison
    s.texte(40, 962, "chaîne de", "note")
    s.texte(40, 984, "livraison", "note")
    s.carte(272, 920, 230, 110, "Dépôt GitHub", ["code + k8s/ (Kustomize)", "branches protégées"], pas=20)
    s.carte(582, 920, 530, 110, "GitHub Actions", ["tests unitaires · intégration · acceptation",
                                                    "Sonar · CodeQL · Trivy · Gitleaks · ZAP"], pas=20)
    s.carte(1192, 920, 260, 110, "GHCR", ["image signée (Cosign)", "SBOM (Syft)"], role="bordeaux", pas=20)

    # --- Flux ---------------------------------------------------------------------
    s.fleche([(337, 380), (337, 262), (795, 262)], "bordeaux", label="OIDC : code + PKCE", pos=(600, 254))
    s.fleche([(402, 450), (795, 450)], "encre", label="/  (fichiers de la SPA)", pos=(422, 442), ancre="start")
    s.fleche([(402, 600), (495, 600)], "encre", label="/api/troc", pos=(448, 590))
    s.fleche([(402, 692), (1150, 692), (1150, 652)], "encre", label="/api/notifications", pos=(905, 684))
    s.fleche([(700, 548), (700, 306), (795, 306)], "bordeaux", tirets=True, label="JWKS", pos=(748, 298), epaisseur=1.8)
    s.fleche([(1120, 548), (1120, 326)], "bordeaux", tirets=True, label="JWKS", pos=(1110, 530), ancre="end", epaisseur=1.8)
    s.fleche([(715, 585), (795, 585)], "sarcelle", label="publie", pos=(755, 575))
    s.fleche([(1015, 585), (1095, 585)], "sarcelle", label="consomme", pos=(1055, 575))
    s.fleche([(605, 652), (605, 728)], "sarcelle", label="JDBC", pos=(615, 718), ancre="start")
    s.fleche([(1250, 652), (1250, 728)], "sarcelle", label="JDBC", pos=(1260, 718), ancre="start")
    s.fleche([(1352, 400), (1420, 400)], "graphite", tirets=True)
    s.fleche([(1420, 752), (1352, 752)], "graphite", tirets=True, label="déploie", pos=(1386, 742))
    s.fleche([(502, 975), (582, 975)], "encre", label="PR", pos=(542, 965))
    s.fleche([(1112, 975), (1192, 975)], "encre", label="publie", pos=(1152, 965))
    s.fleche([(1322, 920), (1322, 858)], "graphite", tirets=True, label="pull des images", pos=(1332, 908), ancre="start")
    s.fleche([(1625, 804), (1625, 878), (387, 878), (387, 920)], "graphite", tirets=True,
             label="surveille le dépôt (GitOps)", pos=(860, 873))
    return s


# =====================================================================================
# 2. Architecture cible (macroscopique, sans technologies)
# =====================================================================================
def architecture_cible():
    s = Schema()
    s.entete("La Petite Maison de l'Épouvante — dossier technique v1",
             "Architecture cible de la plateforme",
             "Vue macroscopique : composants et responsabilités, indépendamment des technologies")
    s.legende(1290, 60, [
        ("encre", False, "requêtes des utilisateurs"),
        ("sarcelle", False, "événements métier"),
        ("bordeaux", False, "contrôle d'accès"),
        ("graphite", True, "intégration avec le SI"),
    ])
    s.texte(1290, 140, "Ombre bordeaux + tampon : périmètre du POC v1", "note")

    # Utilisateurs
    for cy, nom, det in ((262, "Internaute", "news, catalogue"), (418, "Membre", "achats, troc, chat"),
                         (574, "Abonné", "fanzine, liseuse"), (730, "Modérateur", "communauté"),
                         (884, "Équipe PME", "back-office")):
        s.personne(110, cy, nom, det)
    s._a("fleche", f'<path d="M196,236 L208,236 L208,810 L196,810" fill="none" stroke="{C["encre"]}" stroke-width="2.2"/>')

    # Canaux
    s.carte(240, 210, 180, 560, "Interface web", ["responsive", "RGAA", "fr / en", "(magasin de", "Londres)"], pas=22)
    s.carte(240, 800, 180, 150, "Back-office", ["catalogue", "commandes", "modération"], pas=22)

    # Entrée et identités
    s.carte(470, 210, 170, 560, "Point", ["routage", "limitation", "de débit", "journal", "des accès"],
            role="bordeaux", titre2="d'entrée", pas=22)
    s.carte(470, 800, 170, 150, "Identités", ["comptes, rôles", "connexion"], role="bordeaux",
            titre2="et accès", pas=22)

    # Domaines métier
    s.panneau(690, 200, 810, 600, "domaines métier — chacun possède ses données", tirets="6 5")
    groupes = [
        (715, "Commerce", [("Catalogue produits", None), ("Panier et commandes", None), ("Paiement", None),
                           ("Abonnements fanzine", None), ("Liseuse numérique", None)], [("Enchères", "v2")]),
        (980, "Communauté", [("Troc", "POC"), ("Modération", "POC"), ("Notifications", "POC"),
                             ("Recommandations", None), ("Chat", None)], []),
        (1245, "Contenus et diffusion", [("News et articles", None), ("Recherche", None)],
         [("Diffusion Evil Ed", "v2"), ("Projections festival", "v3")]),
    ]
    for x, nom, cartes, futures in groupes:
        s.texte(x + 2, 248, nom, "ns")
        y = 266
        for titre, poc in cartes:
            s.carte(x, y, 232, 62, titre, role="bordeaux" if poc else "neutre", tampon=poc, cls="cts")
            y += 76
        for titre, v in futures:
            s.carte_future(x, y, 232, 62, titre, v)
            y += 76

    # Bus et données
    s.carte(690, 830, 810, 58, "Bus d'événements", [], role="sarcelle")
    s.texte(960, 864, "article proposé · prix modifié · commande payée · stock bas", "cl")
    s.carte(690, 912, 810, 58, "Données", [], role="sarcelle")
    s.texte(960, 946, "une base par domaine · stockage de fichiers (numéros, photos)", "cl")

    # SI existant et partenaires
    s.panneau(1545, 200, 335, 770, "SI existant et partenaires", couleur=C["graphite"])
    externes = [("Stocks des magasins", "Angoulême · Aix · Lyon · Londres"), ("Caisses des magasins", None),
                ("CRM", None), ("Fournisseurs", None), ("Prestataire de paiement", None),
                ("La Poste", "expéditions"), ("E-mails, newsletter", None)]
    y = 232
    for titre, det in externes:
        h = 82 if det else 62
        s.carte(1566, y, 290, h, titre, [det] if det else [], pas=19, cls="cts")
        y += h + 18
    s.texte(1566, 905, "intégration par événements :", "note")
    s.texte(1566, 928, "fin des échanges CSV manuels", "note")

    # Socle transverse
    s.carte(240, 1000, 1640, 54, "Socle transverse", [], role="neutre")
    s.texte(470, 1034, "observabilité · gestion des incidents de sécurité · sauvegardes · hébergement Union européenne (RGPD)",
            "cl")

    # Flux
    s.fleche([(208, 490), (240, 490)], "encre")
    s.fleche([(160, 905), (240, 905)], "encre")
    s.fleche([(420, 490), (470, 490)], "encre")
    s.fleche([(420, 875), (470, 875)], "encre")
    s.fleche([(555, 800), (555, 770)], "bordeaux", label="jetons", pos=(565, 792), ancre="start")
    s.fleche([(640, 490), (690, 490)], "encre")
    s.fleche([(1095, 800), (1095, 830)], "sarcelle", double=True)
    s.fleche([(1095, 888), (1095, 912)], "sarcelle")
    s.fleche([(1500, 859), (1545, 859)], "graphite", tirets=True, double=True)
    return s


if __name__ == "__main__":
    SORTIE.mkdir(parents=True, exist_ok=True)
    for nom, fabrique in (("architecture-technique", architecture_technique), ("architecture-cible", architecture_cible)):
        (SORTIE / f"{nom}.svg").write_text(fabrique().svg(), encoding="utf-8")
        print(f"écrit : {SORTIE / (nom + '.svg')}")
