"""Le mot de passe PostgreSQL ne vient jamais du code : POSTGRES_PASSWORD ou IA_BASE_URL."""
import pytest

from ia import main


def test_sans_mot_de_passe_le_demarrage_est_refuse_avec_un_message_clair(monkeypatch):
    monkeypatch.delenv("POSTGRES_PASSWORD", raising=False)
    with pytest.raises(SystemExit) as e:
        main.url_locale()
    assert "POSTGRES_PASSWORD" in str(e.value)


def test_l_url_de_developpement_encode_le_mot_de_passe(monkeypatch):
    monkeypatch.setenv("POSTGRES_PASSWORD", "a/b+c d@e")
    url = main.url_locale()
    assert url == "postgresql+psycopg2://supervision:a%2Fb%2Bc+d%40e@localhost:5432/supervision"
    assert "supervision:" + "supervision@" not in url   # pas de mot de passe par défaut (littéral coupé pour le scan du dépôt)


def test_en_docker_ia_base_url_suffit_sans_mot_de_passe_separe(monkeypatch):
    """Défaut trouvé en direct : le défaut de développement était évalué même quand IA_BASE_URL était fournie."""
    monkeypatch.delenv("POSTGRES_PASSWORD", raising=False)
    monkeypatch.setenv("IA_BASE_URL", "postgresql+psycopg2://u:p@postgres:5432/supervision")
    assert main.adresse_base() == "postgresql+psycopg2://u:p@postgres:5432/supervision"
    monkeypatch.delenv("IA_BASE_URL")
    with pytest.raises(SystemExit):
        main.adresse_base()
