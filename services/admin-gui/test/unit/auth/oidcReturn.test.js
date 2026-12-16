import { describe, expect, it } from 'vitest';
import { returnAfterConfirm } from '../../../src/domains/auth/entity/OidcReturn.js';

describe('OidcReturn', () => {
    it('goesBackToTheSavedPlaceAndSaysWhetherItWorked', () => {
        expect(returnAfterConfirm('?confirmed=oidc', '/admin/users')).toEqual({ path: '/admin/users', message: 'auth.oidcConfirmed' });
        expect(returnAfterConfirm('?confirmed=failed', '/admin/account')).toEqual({ path: '/admin/account', message: 'auth.oidcConfirmFailed' });
    });

    it('saysNothingWithoutTheParameter', () => {
        expect(returnAfterConfirm('', '/admin/users')).toBe(null);
        expect(returnAfterConfirm('?confirmed=yes', '/admin/users')).toBe(null);
    });

    it('neverLeadsOutOfTheAdmin', () => {
        // nothing saved, another site, or a path that browsers read as another host
        expect(returnAfterConfirm('?confirmed=oidc', null).path).toBe('/admin/pages');
        expect(returnAfterConfirm('?confirmed=oidc', 'https://example.org/admin/').path).toBe('/admin/pages');
        expect(returnAfterConfirm('?confirmed=oidc', '//example.org/admin/').path).toBe('/admin/pages');
        expect(returnAfterConfirm('?confirmed=oidc', '/admin//example.org').path).toBe('/admin/pages');
    });
});
