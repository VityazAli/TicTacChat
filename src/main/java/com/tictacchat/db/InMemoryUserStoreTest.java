package com.tictacchat.db;

class InMemoryUserStoreTest extends UserStoreContractTest {

    @Override
    protected UserStore create() {
        return new InMemoryUserStore();
    }
}
