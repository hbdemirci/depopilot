package com.depopilot.server.customer;

public record CustomerView(Long id, String name, String address, String city, String district, double lat,
        double lon) {

    public static CustomerView from(Customer c) {
        return new CustomerView(c.getId(), c.getName(), c.getAddress(), c.getCity(), c.getDistrict(), c.getLat(),
                c.getLon());
    }
}
