// Couverture lcov pour SonarQube : mêmes specs que « ng test », exécutées par Jest directement (le builder Jest d'Angular 18
// n'expose pas la couverture). `npm test` reste la commande de référence.
module.exports = {
  preset: 'jest-preset-angular',
  setupFilesAfterEnv: ['<rootDir>/setup-jest.ts'],
  testEnvironment: 'jsdom',
  testMatch: ['<rootDir>/src/**/*.spec.ts'],
  collectCoverageFrom: ['src/app/**/*.ts', '!src/**/*.spec.ts', '!src/**/*.testing.ts', '!src/main.ts'],
  coverageReporters: ['lcov', 'text-summary'],
  coverageDirectory: 'coverage',
};
