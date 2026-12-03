// Garde-fou de infra/nginx/nginx.conf, lancé avant les tests (pretest).
// Un « location /api/xxx/ » (barre finale) avec proxy_pass fait répondre nginx à « /api/xxx » (liste, création) par une
// redirection 301 vers http://localhost/api/xxx/ SANS le port 4200 : le navigateur échoue alors sans atteindre la gateway
// et l'interface affiche « Service injoignable » (enregistrement d'une campagne, recette 17.A).
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const chemin = join(dirname(fileURLToPath(import.meta.url)), '..', '..', 'infra', 'nginx', 'nginx.conf');
const conf = readFileSync(chemin, 'utf-8');
const locations = Array.from(conf.matchAll(/^\s*location\s+(?:[~^=*]+\s+)?(\S+)\s*\{/gm)).map((m) => m[1]);
const erreurs = [];

for (const l of locations.filter((x) => /^\/api\/.+\/$/.test(x))) {
  erreurs.push(`location ${l} : une barre finale provoque une redirection 301 de ${l.slice(0, -1)} sans le port`);
}
if (!locations.includes('/api/campagnes')) {
  erreurs.push('il manque « location /api/campagnes » (sans barre finale) pour le téléversement des visuels');
} else {
  const bloc = conf.slice(conf.indexOf('location /api/campagnes'));
  if (!/client_max_body_size\s+6m/.test(bloc.slice(0, bloc.indexOf('}')))) {
    erreurs.push('« location /api/campagnes » doit fixer client_max_body_size 6m');
  }
}
if (erreurs.length) {
  console.error('nginx.conf invalide :\n - ' + erreurs.join('\n - '));
  process.exit(1);
}
console.log('nginx.conf : locations /api conformes (' + locations.join(', ') + ')');
