package com.stocktracker.screener;

/**
 * Index whose stocks the screener scans. Constituents come from niftyindices.com, with a
 * bundled copy as fallback. Midcaps swing more than large caps, so their volatility limit
 * is higher; everything else in the strategy is the same.
 */
public enum IndexUniverse {
    NIFTY50("Nifty 50", "ind_nifty50list.csv", "universes/nifty50.csv", 35),
    MIDCAP_SELECT("Nifty Midcap Select", "ind_niftymidcapselect_list.csv", "universes/midcap-select.csv", 45);

    private final String label;
    private final String remoteFile;
    private final String bundledFile;
    private final double maxVolatility;

    IndexUniverse(String label, String remoteFile, String bundledFile, double maxVolatility) {
        this.label = label;
        this.remoteFile = remoteFile;
        this.bundledFile = bundledFile;
        this.maxVolatility = maxVolatility;
    }

    public String label() {
        return label;
    }

    String remoteFile() {
        return remoteFile;
    }

    String bundledFile() {
        return bundledFile;
    }

    /** Annualised % volatility above which a stock is too jumpy to pass. */
    public double maxVolatility() {
        return maxVolatility;
    }
}
