package com.krikbuzz.live.simulator;

import java.util.List;
import java.util.Map;

public final class TeamRoster {

    private static final Map<String, List<String>> ROSTERS = Map.ofEntries(
            Map.entry("demo-a", List.of("Aarav Nair", "Vihaan Rao", "Kabir Menon", "Ishaan Pillai", "Arjun Bhatt",
                    "Dev Kulkarni", "Neel Verma", "Rudra Iyer", "Samar Khanna", "Yash Tandon", "Om Prakash")),
            Map.entry("demo-b", List.of("Zain Qureshi", "Aditya Sethi", "Reyansh Gill", "Vivaan Malik", "Krish Anand",
                    "Shaurya Bedi", "Tanay Ghosh", "Veer Chauhan", "Harsh Vora", "Pranav Dutta", "Lakshya Rane")),
            Map.entry("India", List.of("Rohit Sharma", "Shubman Gill", "Virat Kohli", "Suryakumar Yadav",
                    "Rishabh Pant", "Hardik Pandya", "Ravindra Jadeja", "Kuldeep Yadav", "Jasprit Bumrah",
                    "Mohammed Siraj", "KL Rahul")),
            Map.entry("Pakistan", List.of("Saim Ayub", "Mohammad Rizwan", "Babar Azam", "Salman Ali Agha",
                    "Fakhar Zaman", "Shadab Khan", "Iftikhar Ahmed", "Shaheen Shah Afridi", "Naseem Shah",
                    "Haris Rauf", "Abrar Ahmed")),
            Map.entry("Australia", List.of("Travis Head", "Steve Smith", "Marnus Labuschagne", "Mitchell Marsh",
                    "Glenn Maxwell", "Alex Carey", "Cameron Green", "Pat Cummins", "Mitchell Starc",
                    "Josh Hazlewood", "Adam Zampa")),
            Map.entry("England", List.of("Phil Salt", "Jos Buttler", "Joe Root", "Harry Brook", "Ben Stokes",
                    "Liam Livingstone", "Jonny Bairstow", "Sam Curran", "Jofra Archer", "Mark Wood", "Adil Rashid")),
            Map.entry("Chennai Super Kings", List.of("Ruturaj Gaikwad", "Devon Conway", "Rachin Ravindra",
                    "Shivam Dube", "Ravindra Jadeja", "MS Dhoni", "Daryl Mitchell", "Deepak Chahar",
                    "Maheesh Theekshana", "Matheesha Pathirana", "Tushar Deshpande")),
            Map.entry("Mumbai Indians", List.of("Rohit Sharma", "Ishan Kishan", "Suryakumar Yadav", "Tilak Varma",
                    "Hardik Pandya", "Tim David", "Naman Dhir", "Piyush Chawla", "Jasprit Bumrah",
                    "Gerald Coetzee", "Akash Madhwal")),
            Map.entry("Royal Challengers Bengaluru", List.of("Virat Kohli", "Faf du Plessis", "Rajat Patidar",
                    "Glenn Maxwell", "Cameron Green", "Dinesh Karthik", "Mahipal Lomror", "Yash Dayal",
                    "Mohammed Siraj", "Alzarri Joseph", "Lockie Ferguson")),
            Map.entry("Kolkata Knight Riders", List.of("Phil Salt", "Sunil Narine", "Venkatesh Iyer",
                    "Shreyas Iyer", "Rinku Singh", "Andre Russell", "Ramandeep Singh", "Mitchell Starc",
                    "Harshit Rana", "Varun Chakravarthy", "Vaibhav Arora")));

    private TeamRoster() {}

    public static List<String> forTeam(String matchId, String team, int innings) {
        if ("demo".equals(matchId)) {
            return "Blue Falcons".equals(team) || "demo-a".equals(team) ? ROSTERS.get("demo-a") : ROSTERS.get("demo-b");
        }
        List<String> roster = ROSTERS.get(team);
        return roster == null ? List.of() : roster;
    }

    public static Map<String, List<String>> rosters() {
        return ROSTERS;
    }
}
