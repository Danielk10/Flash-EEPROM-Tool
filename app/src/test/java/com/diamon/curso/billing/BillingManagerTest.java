package com.diamon.curso.billing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.AcknowledgePurchaseResponseListener;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.ProductDetailsResponseListener;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesResponseListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryProductDetailsResult;
import com.android.billingclient.api.QueryPurchasesParams;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Pruebas unitarias para BillingManager en Flash SPI Tool:
 * - Persistencia y lectura de estado Pro/sin anuncios en SharedPreferences.
 * - Ciclo de reconocimiento (Acknowledge) de compras permanentes sin consumo.
 * - Manejo de estados de compra (Purchased, Pending, Item Already Owned).
 * - Soporte para IDs remove_ads_pro, remove_ads y donacion_pizza.
 * - Lanzamiento del flujo de facturación (launchPurchaseFlow).
 * - Gestión de ciclo de vida (startConnection, destroy).
 */
public class BillingManagerTest {

    private Context mockContext;
    private SharedPreferences mockPrefs;
    private SharedPreferences.Editor mockEditor;
    private BillingClient mockBillingClient;
    private BillingManager.BillingListener mockListener;
    private BillingManager billingManager;
    private MockedStatic<TextUtils> mockedTextUtils;

    private Map<String, Boolean> prefsMap;

    @Before
    public void setUp() {
        mockedTextUtils = mockStatic(TextUtils.class);
        mockedTextUtils.when(() -> TextUtils.isEmpty(any())).thenAnswer(invocation -> {
            CharSequence cs = invocation.getArgument(0);
            return cs == null || cs.length() == 0;
        });

        mockContext = mock(Context.class);
        mockPrefs = mock(SharedPreferences.class);
        mockEditor = mock(SharedPreferences.Editor.class);
        mockBillingClient = mock(BillingClient.class);
        mockListener = mock(BillingManager.BillingListener.class);

        prefsMap = new HashMap<>();

        when(mockContext.getApplicationContext()).thenReturn(mockContext);
        when(mockContext.getSharedPreferences(eq(BillingManager.PREFS_NAME), anyInt())).thenReturn(mockPrefs);

        when(mockPrefs.getBoolean(anyString(), anyBoolean())).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            boolean defaultValue = invocation.getArgument(1);
            return prefsMap.getOrDefault(key, defaultValue);
        });

        when(mockPrefs.edit()).thenReturn(mockEditor);
        when(mockEditor.putBoolean(anyString(), anyBoolean())).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            boolean value = invocation.getArgument(1);
            prefsMap.put(key, value);
            return mockEditor;
        });

        billingManager = new BillingManager(mockContext, mockListener, mockBillingClient);
        // Los tests de lanzamiento simulan una instalación de Play Store.
        billingManager.setPlayInstallOverride(true);
    }

    @After
    public void tearDown() {
        if (mockedTextUtils != null) {
            mockedTextUtils.close();
        }
    }

    @Test
    public void initialState_noAdsRemovedByDefault() {
        assertFalse(billingManager.isAdsRemoved());
        assertFalse(billingManager.isProPurchased());
    }

    @Test
    public void isAdsRemoved_returnsTrueWhenKeyAdsRemovedSet() {
        prefsMap.put(BillingManager.KEY_ADS_REMOVED, true);
        assertTrue(billingManager.isAdsRemoved());
        assertTrue(billingManager.isProPurchased());
    }

    @Test
    public void isAdsRemoved_returnsTrueWhenKeyProUserSet() {
        prefsMap.put(BillingManager.KEY_PRO_USER, true);
        assertTrue(billingManager.isAdsRemoved());
    }

    @Test
    public void staticIsAdsRemoved_readsDirectlyFromPrefs() {
        assertFalse(BillingManager.isAdsRemoved(mockContext));
        prefsMap.put(BillingManager.KEY_ADS_REMOVED, true);
        assertTrue(BillingManager.isAdsRemoved(mockContext));
    }

    @Test
    public void setAdsRemoved_persistsInPrefsAndNotifiesListener() {
        billingManager.setAdsRemoved(true);

        verify(mockEditor).putBoolean(BillingManager.KEY_ADS_REMOVED, true);
        verify(mockEditor).putBoolean(BillingManager.KEY_PRO_USER, true);
        verify(mockEditor).apply();
        verify(mockListener).onAdsRemovedChanged(true);
        assertTrue(billingManager.isAdsRemoved());
    }

    @Test
    public void setAdsRemoved_doesNotNotifyWhenValueDoesNotChange() {
        billingManager.setAdsRemoved(false);
        verify(mockListener, never()).onAdsRemovedChanged(anyBoolean());
    }

    @Test
    public void handlePurchase_acknowledgedPurchase_activatesAdsRemovedDirectly() {
        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_REMOVE_ADS));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);
        when(purchase.isAcknowledged()).thenReturn(true);

        billingManager.handlePurchase(purchase);

        assertTrue(billingManager.isAdsRemoved());
        verify(mockListener).onAdsRemovedChanged(true);
        verify(mockBillingClient, never()).acknowledgePurchase(any(), any());
    }

    @Test
    public void handlePurchase_unacknowledgedPurchase_triggersAcknowledgeFlow() {
        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_REMOVE_ADS));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);
        when(purchase.isAcknowledged()).thenReturn(false);
        when(purchase.getPurchaseToken()).thenReturn("mock_token_12345");

        BillingResult okResult = mock(BillingResult.class);
        when(okResult.getResponseCode()).thenReturn(BillingClient.BillingResponseCode.OK);

        doAnswer(invocation -> {
            AcknowledgePurchaseResponseListener listener = invocation.getArgument(1);
            listener.onAcknowledgePurchaseResponse(okResult);
            return null;
        }).when(mockBillingClient).acknowledgePurchase(any(AcknowledgePurchaseParams.class), any());

        billingManager.handlePurchase(purchase);

        verify(mockBillingClient).acknowledgePurchase(any(AcknowledgePurchaseParams.class), any());
        assertTrue(billingManager.isAdsRemoved());
        verify(mockListener).onAdsRemovedChanged(true);
    }

    @Test
    public void handlePurchase_unacknowledgedPurchase_handlesAcknowledgeError() {
        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_REMOVE_ADS));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);
        when(purchase.isAcknowledged()).thenReturn(false);
        when(purchase.getPurchaseToken()).thenReturn("mock_token_12345");

        BillingResult errorResult = mock(BillingResult.class);
        when(errorResult.getResponseCode()).thenReturn(BillingClient.BillingResponseCode.ERROR);
        when(errorResult.getDebugMessage()).thenReturn("Network timeout");

        doAnswer(invocation -> {
            AcknowledgePurchaseResponseListener listener = invocation.getArgument(1);
            listener.onAcknowledgePurchaseResponse(errorResult);
            return null;
        }).when(mockBillingClient).acknowledgePurchase(any(AcknowledgePurchaseParams.class), any());

        billingManager.handlePurchase(purchase);

        verify(mockBillingClient).acknowledgePurchase(any(AcknowledgePurchaseParams.class), any());
        assertFalse(billingManager.isAdsRemoved());
        verify(mockListener).onBillingError(eq("Failed to acknowledge purchase: Network timeout"));
    }

    @Test
    public void handlePurchase_pendingPurchase_doesNotEnableAdsRemoved() {
        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_REMOVE_ADS));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PENDING);

        billingManager.handlePurchase(purchase);

        assertFalse(billingManager.isAdsRemoved());
        verify(mockListener, never()).onAdsRemovedChanged(anyBoolean());
    }

    @Test
    public void handlePurchase_alternativeProductId_activatesAdsRemoved() {
        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_REMOVE_ADS_ALT));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);
        when(purchase.isAcknowledged()).thenReturn(true);

        billingManager.handlePurchase(purchase);

        assertTrue(billingManager.isAdsRemoved());
        verify(mockListener).onAdsRemovedChanged(true);
    }

    @Test
    public void handlePurchase_pizzaProductId_activatesAdsRemovedPermanently() {
        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_PIZZA));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);
        when(purchase.isAcknowledged()).thenReturn(true);

        billingManager.handlePurchase(purchase);

        assertTrue(billingManager.isAdsRemoved());
        verify(mockListener).onAdsRemovedChanged(true);
    }

    @Test
    public void handlePurchase_otherProduct_ignored() {
        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList("other_product"));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);

        billingManager.handlePurchase(purchase);

        assertFalse(billingManager.isAdsRemoved());
        verify(mockBillingClient, never()).acknowledgePurchase(any(), any());
    }

    @Test
    public void onPurchasesUpdated_itemAlreadyOwned_restoresPurchase() {
        BillingResult result = mock(BillingResult.class);
        when(result.getResponseCode()).thenReturn(BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED);

        billingManager.onPurchasesUpdated(result, null);

        assertTrue(billingManager.isAdsRemoved());
        verify(mockListener).onAdsRemovedChanged(true);
    }

    @Test
    public void onPurchasesUpdated_ok_processesPurchases() {
        BillingResult result = mock(BillingResult.class);
        when(result.getResponseCode()).thenReturn(BillingClient.BillingResponseCode.OK);

        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_REMOVE_ADS));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);
        when(purchase.isAcknowledged()).thenReturn(true);

        billingManager.onPurchasesUpdated(result, Collections.singletonList(purchase));

        assertTrue(billingManager.isAdsRemoved());
    }

    @Test
    public void onPurchasesUpdated_error_notifiesBillingError() {
        BillingResult result = mock(BillingResult.class);
        when(result.getResponseCode()).thenReturn(BillingClient.BillingResponseCode.ERROR);
        when(result.getDebugMessage()).thenReturn("Fatal billing error");

        billingManager.onPurchasesUpdated(result, null);

        verify(mockListener).onBillingError(eq("Purchase failed (6): Fatal billing error"));
    }

    @Test
    public void isPlayInstaller_onlyAcceptsGooglePlay() {
        assertTrue(BillingManager.isPlayInstaller("com.android.vending"));
        assertFalse(BillingManager.isPlayInstaller(null));
        assertFalse(BillingManager.isPlayInstaller("com.android.packageinstaller"));
        assertFalse(BillingManager.isPlayInstaller("com.github.android"));
    }

    @Test
    public void isPlayInstallAvailable_usesOverride() {
        billingManager.setPlayInstallOverride(false);
        assertFalse(billingManager.isPlayInstallAvailable());

        billingManager.setPlayInstallOverride(true);
        assertTrue(billingManager.isPlayInstallAvailable());
    }

    @Test
    public void launchPurchaseFlow_whenNotPlayInstall_doesNotLaunchFlow() {
        billingManager.setPlayInstallOverride(false);
        Activity mockActivity = mock(Activity.class);
        when(mockBillingClient.isReady()).thenReturn(true);
        ProductDetails mockDetails = mock(ProductDetails.class);
        when(mockDetails.zza()).thenReturn("dummy_product_json");
        billingManager.setRemoveAdsDetails(mockDetails);

        assertFalse(billingManager.launchPurchaseFlow(mockActivity));
        verify(mockBillingClient, never()).launchBillingFlow(any(), any());
    }

    @Test
    public void launchPurchaseFlow_productOverload_whenNotPlayInstall_doesNotLaunchFlow() {
        billingManager.setPlayInstallOverride(false);
        Activity mockActivity = mock(Activity.class);

        billingManager.launchPurchaseFlow(mockActivity, BillingManager.PRODUCT_ID_REMOVE_ADS);

        verify(mockBillingClient, never()).launchBillingFlow(any(), any());
    }

    @Test
    public void launchPurchaseFlow_withNoDetails_queriesProductsAndReturnsFalse() {
        Activity mockActivity = mock(Activity.class);
        when(mockBillingClient.isReady()).thenReturn(true);
        assertFalse(billingManager.launchPurchaseFlow(mockActivity));
        verify(mockListener).onBillingError(anyString());
    }

    @Test
    public void launchPurchaseFlow_whenActivityIsFinishing_returnsFalse() {
        Activity mockActivity = mock(Activity.class);
        when(mockActivity.isFinishing()).thenReturn(true);
        assertFalse(billingManager.launchPurchaseFlow(mockActivity));
        verify(mockBillingClient, never()).launchBillingFlow(any(), any());
    }

    @Test
    public void launchPurchaseFlow_whenBillingClientNotReady_reconnectsAndReturnsFalse() {
        Activity mockActivity = mock(Activity.class);
        when(mockBillingClient.isReady()).thenReturn(false);
        assertFalse(billingManager.launchPurchaseFlow(mockActivity));
        verify(mockBillingClient).startConnection(any());
        verify(mockListener).onBillingError(anyString());
    }

    @Test
    public void launchPurchaseFlow_whenLaunchThrowsRuntimeException_catchesAndNotifiesError() {
        Activity mockActivity = mock(Activity.class);
        when(mockBillingClient.isReady()).thenReturn(true);
        ProductDetails mockDetails = mock(ProductDetails.class);
        when(mockDetails.zza()).thenReturn("dummy_product_json");
        billingManager.setRemoveAdsDetails(mockDetails);

        when(mockBillingClient.launchBillingFlow(eq(mockActivity), any(BillingFlowParams.class)))
                .thenThrow(new RuntimeException("Simulated ProxyBillingActivity failure"));

        assertFalse(billingManager.launchPurchaseFlow(mockActivity));
        verify(mockListener).onBillingError(anyString());
    }

    @Test
    public void launchPurchaseFlow_withDetails_launchesFlow() {
        Activity mockActivity = mock(Activity.class);
        when(mockBillingClient.isReady()).thenReturn(true);
        ProductDetails mockDetails = mock(ProductDetails.class);
        when(mockDetails.zza()).thenReturn("dummy_product_json");
        billingManager.setRemoveAdsDetails(mockDetails);

        BillingResult okResult = mock(BillingResult.class);
        when(okResult.getResponseCode()).thenReturn(BillingClient.BillingResponseCode.OK);
        when(mockBillingClient.launchBillingFlow(eq(mockActivity), any(BillingFlowParams.class))).thenReturn(okResult);

        assertTrue(billingManager.launchPurchaseFlow(mockActivity));

        ArgumentCaptor<BillingFlowParams> captor = ArgumentCaptor.forClass(BillingFlowParams.class);
        verify(mockBillingClient).launchBillingFlow(eq(mockActivity), captor.capture());
    }

    @Test
    public void queryActivePurchases_findsActivePurchase_restoresAdsRemoved() {
        BillingResult okResult = mock(BillingResult.class);
        when(okResult.getResponseCode()).thenReturn(BillingClient.BillingResponseCode.OK);

        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_REMOVE_ADS));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);
        when(purchase.isAcknowledged()).thenReturn(true);

        doAnswer(invocation -> {
            PurchasesResponseListener listener = invocation.getArgument(1);
            listener.onQueryPurchasesResponse(okResult, Collections.singletonList(purchase));
            return null;
        }).when(mockBillingClient).queryPurchasesAsync(any(QueryPurchasesParams.class), any());

        billingManager.queryActivePurchases();

        assertTrue(billingManager.isAdsRemoved());
    }

    @Test
    public void destroy_endsConnection() {
        when(mockBillingClient.isReady()).thenReturn(true);
        billingManager.destroy();

        verify(mockBillingClient).endConnection();
        assertNull(billingManager.getBillingListener());
        assertFalse(billingManager.isServiceConnected());
    }

    @Test
    public void isEmulatorSignature_detectsCommonEmulators() {
        assertTrue(BillingManager.isEmulatorSignature(
                "google/sdk_gphone64_x86_64/emu64x:11/RQ2A/1234:userdebug/dev-keys",
                "sdk_gphone64_x86_64", "sdk_gphone64_x86_64", "ranchu"));
        assertTrue(BillingManager.isEmulatorSignature(
                "generic_x86_64", "Android SDK built for x86_64", "sdk_phone_x86_64", "goldfish"));
        assertFalse(BillingManager.isEmulatorSignature(
                "google/husky/husky:14/AP1A/1234:user/release-keys",
                "Pixel 8 Pro", "husky", "husky"));
        assertFalse(BillingManager.isEmulatorSignature(null, null, null, null));
    }

    @Test
    public void launchPurchaseFlow_whenEmulator_doesNotLaunchFlow() {
        billingManager.setEmulatorOverride(true);
        Activity mockActivity = mock(Activity.class);
        when(mockBillingClient.isReady()).thenReturn(true);
        ProductDetails mockDetails = mock(ProductDetails.class);
        when(mockDetails.zza()).thenReturn("dummy_product_json");
        billingManager.setRemoveAdsDetails(mockDetails);

        assertFalse(billingManager.launchPurchaseFlow(mockActivity));
        verify(mockBillingClient, never()).launchBillingFlow(any(), any());
        verify(mockListener).onBillingError(anyString());
    }

    @Test
    public void launchPurchaseFlow_productOverload_whenEmulator_doesNotLaunchFlow() {
        billingManager.setEmulatorOverride(true);
        Activity mockActivity = mock(Activity.class);

        billingManager.launchPurchaseFlow(mockActivity, BillingManager.PRODUCT_ID_REMOVE_ADS);

        verify(mockBillingClient, never()).launchBillingFlow(any(), any());
        verify(mockListener).onPurchaseError(anyString());
    }

    @Test
    public void launchPurchaseFlow_afterDestroy_returnsFalse() {
        when(mockBillingClient.isReady()).thenReturn(true);
        billingManager.destroy();

        Activity activity = mock(Activity.class);

        assertFalse(billingManager.launchPurchaseFlow(activity));
        verify(mockBillingClient, never()).launchBillingFlow(any(Activity.class), any(BillingFlowParams.class));
    }

    @Test
    public void destroy_stalePurchasesUpdatedCallback_isIgnored() {
        when(mockBillingClient.isReady()).thenReturn(true);
        billingManager.destroy();

        BillingResult okResult = mock(BillingResult.class);
        when(okResult.getResponseCode()).thenReturn(BillingClient.BillingResponseCode.OK);

        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_REMOVE_ADS));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);
        when(purchase.isAcknowledged()).thenReturn(true);

        billingManager.onPurchasesUpdated(okResult, Collections.singletonList(purchase));

        assertFalse(billingManager.isAdsRemoved());
        verify(mockListener, never()).onAdsRemovedChanged(anyBoolean());
    }

    @Test
    public void destroy_staleQueryProductsCallback_isIgnored() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProductDetailsResponseListener> captor =
                ArgumentCaptor.forClass(ProductDetailsResponseListener.class);

        billingManager.queryProducts();
        verify(mockBillingClient).queryProductDetailsAsync(any(QueryProductDetailsParams.class), captor.capture());

        when(mockBillingClient.isReady()).thenReturn(true);
        billingManager.destroy();

        BillingResult okResult = mock(BillingResult.class);
        when(okResult.getResponseCode()).thenReturn(BillingClient.BillingResponseCode.OK);

        ProductDetails details = mock(ProductDetails.class);
        when(details.getProductId()).thenReturn(BillingManager.PRODUCT_ID_REMOVE_ADS);
        when(details.getOneTimePurchaseOfferDetails()).thenReturn(null);

        QueryProductDetailsResult queryResult = mock(QueryProductDetailsResult.class);
        when(queryResult.getProductDetailsList()).thenReturn(Collections.singletonList(details));

        captor.getValue().onProductDetailsResponse(okResult, queryResult);

        assertNull(billingManager.getRemoveAdsDetails());
        verify(mockListener, never()).onPriceLoaded(anyString());
    }

    @Test
    public void destroy_staleQueryPurchasesCallback_isIgnored() {
        when(mockBillingClient.isReady()).thenReturn(true);

        BillingResult okResult = mock(BillingResult.class);
        when(okResult.getResponseCode()).thenReturn(BillingClient.BillingResponseCode.OK);

        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_REMOVE_ADS));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);
        when(purchase.isAcknowledged()).thenReturn(true);

        doAnswer(invocation -> {
            PurchasesResponseListener listener = invocation.getArgument(1);
            billingManager.destroy();
            listener.onQueryPurchasesResponse(okResult, Collections.singletonList(purchase));
            return null;
        }).when(mockBillingClient).queryPurchasesAsync(any(QueryPurchasesParams.class), any());

        billingManager.queryActivePurchases();

        assertFalse(billingManager.isAdsRemoved());
        verify(mockListener, never()).onAdsRemovedChanged(anyBoolean());
    }

    @Test
    public void handlePurchase_acknowledgedPurchase_runsOneShotCallbacks() {
        Purchase purchase = mock(Purchase.class);
        when(purchase.getProducts()).thenReturn(Collections.singletonList(BillingManager.PRODUCT_ID_REMOVE_ADS));
        when(purchase.getPurchaseState()).thenReturn(Purchase.PurchaseState.PURCHASED);
        when(purchase.isAcknowledged()).thenReturn(true);

        final int[] calls = {0};
        billingManager.addPurchaseSuccessCallback(() -> calls[0]++);

        billingManager.handlePurchase(purchase);

        assertEquals(1, calls[0]);
        // El callback es de un solo uso: una segunda compra no debe repetirlo.
        billingManager.handlePurchase(purchase);
        assertEquals(1, calls[0]);
    }
}
