"""Labelled test set for the ShotSort comparison: (filename, expected topic, lines of text).

Filenames follow Android/phone patterns and carry no topic words, as real screenshots usually do.
A few items are intentionally ambiguous or have almost no text; their expected topic is Unclear.
"""
ITEMS = [
    # Educational
    ("Screenshot_2026-12-01-09-10-11-001.png", "Educational", ["Khan Academy", "Newton's laws of motion explained", "Lesson 3: force, mass and acceleration", "Formula: F = m a", "Watch the next lesson on friction"]),
    ("Screenshot_2026-12-01-09-12-40-002.png", "Educational", ["Chapter 5: Chemical reactions", "Study notes for the quiz", "Balancing equations step by step", "Example: 2H2 + O2 -> 2H2O", "Practice questions at the end"]),
    ("Screenshot_2026-12-01-09-15-02-003.png", "Educational", ["HSC Physics lecture", "Thermodynamics chapter 4", "First law of thermodynamics", "Change in internal energy = Q - W", "Class notes, part 2"]),
    ("Screenshot_2026-12-01-09-18-33-004.png", "Educational", ["Biology tutorial: photosynthesis", "Light reaction in the chloroplast", "Concept explained with diagram", "Glucose and oxygen are produced", "Summary of the theory"]),
    # Tech_Educational
    ("Screenshot_2026-12-02-10-01-00-005.png", "Tech_Educational", ["Intro to machine learning", "What is a neural network?", "Deep learning models learn from data", "Training, validation and test sets", "AI explained for beginners"]),
    ("Screenshot_2026-12-02-10-04-21-006.png", "Tech_Educational", ["Linux terminal basics", "Ubuntu commands for beginners", "sudo apt update", "File permissions: chmod and chown", "Cloud servers and networking"]),
    ("Screenshot_2026-12-02-10-07-45-007.png", "Tech_Educational", ["ChatGPT prompt tips", "How to write a good prompt for an LLM", "Gemini and other AI assistants", "Ask for a table or a summary", "Technology news"]),
    ("Screenshot_2026-12-02-10-09-12-008.png", "Tech_Educational", ["Cybersecurity basics", "Protect your network and database", "Use strong passwords and 2FA", "Phishing emails to watch for", "Software updates matter"]),
    # University
    ("Screenshot_2026-12-03-11-00-00-009.png", "University", ["RUET Department of ETE", "Class routine, Level-3 Term-1", "EEE 3101 Monday 9:00 AM", "Lab report submission next week", "Semester final exam schedule"]),
    ("Screenshot_2026-12-03-11-03-30-010.png", "University", ["Notice: Midterm exam routine", "Department of Computer Science", "All students must bring ID cards", "Registration for next semester", "Course credit and syllabus attached"]),
    ("Screenshot_2026-12-03-11-06-05-011.png", "University", ["Assignment 2: Microprocessors", "Submit before the class test", "University portal upload", "Late submission loses marks", "Contact the course teacher"]),
    ("IMG_20261203_111000.jpg", "University", ["BUET admission circular", "Undergraduate admission test", "Application deadline 20 January", "Department list and seats", "University website"]),
    # Programming
    ("Screenshot_2026-12-04-12-00-00-012.png", "Programming", ["Python tutorial", "def factorial(n):", "    if n == 0: return 1", "    return n * factorial(n - 1)", "Recursion explained with a loop example"]),
    ("Screenshot_2026-12-04-12-02-18-013.png", "Programming", ["JavaScript array methods", "const nums = [1, 2, 3];", "nums.map(x => x * 2)", "filter and reduce functions", "React components use these"]),
    ("Screenshot_2026-12-04-12-05-50-014.png", "Programming", ["Git error: failed to push some refs", "hint: Updates were rejected", "git pull --rebase origin main", "Resolve merge conflict in file", "Commit and push again"]),
    ("Screenshot_2026-12-04-12-08-09-015.png", "Programming", ["Data structure: binary search", "int binarySearch(int arr[], int n)", "Time complexity O(log n)", "Algorithm works on sorted arrays", "C++ code example"]),
    # Electronics_Robotics
    ("Screenshot_2026-12-05-13-00-00-016.png", "Electronics_Robotics", ["Arduino line follower robot", "L298N motor driver connections", "IR sensor on the breadboard", "Upload code to the microcontroller", "Servo and motor wiring"]),
    ("Screenshot_2026-12-05-13-02-44-017.png", "Electronics_Robotics", ["ESP32 pinout diagram", "GPIO pins, ADC and PWM", "Connect the relay module", "3.3V logic, do not use 5V", "Datasheet page 12"]),
    ("Screenshot_2026-12-05-13-05-31-018.png", "Electronics_Robotics", ["PCB design checklist", "Trace width for 2A current", "Decoupling capacitor near each IC", "MOSFET gate resistor 100 ohm", "Schematic review"]),
    ("IMG_20261205_131500.jpg", "Electronics_Robotics", ["Lab circuit: voltage divider", "R1 = 10k resistor, R2 = 5k resistor", "Measure output voltage with multimeter", "Transistor as a switch", "LED and diode orientation"]),
    # Jobs_Career
    ("Screenshot_2026-12-06-14-00-00-019_com.linkedin.android.png", "Jobs_Career", ["We are hiring! Junior Embedded Engineer", "Internship, remote position", "Apply with your resume and CV", "Salary negotiable", "Deadline: 30 December"]),
    ("Screenshot_2026-12-06-14-03-10-020.png", "Jobs_Career", ["Job vacancy: Software Engineer", "Requirements: 2 years experience", "Send CV to the recruitment team", "Interview in January", "Career opportunity"]),
    ("Screenshot_2026-12-06-14-06-27-021.png", "Jobs_Career", ["Upwork proposal tips", "Freelance profile that wins jobs", "Write a short cover letter", "Set your hourly rate", "Client interview questions"]),
    ("Screenshot_2026-12-06-14-09-55-022.png", "Jobs_Career", ["Campus recruitment 2026", "Management trainee position", "Online application form", "Aptitude test and interview", "Fresh graduates may apply"]),
    # News
    ("Screenshot_2026-12-07-15-00-00-023.png", "News", ["Breaking news", "Government announces new budget", "Finance minister speaks to reporters", "Inflation remains a concern", "Daily Star report"]),
    ("Screenshot_2026-12-07-15-02-36-024.png", "News", ["Flood situation worsens in the north", "Thousands moved to shelters", "Government sends relief", "Reported by local sources", "News update"]),
    ("Screenshot_2026-12-07-15-05-14-025.png", "News", ["Election commission sets date", "Political parties prepare", "Court hearing on Monday", "Police deployed in the city", "BBC"]),
    ("Screenshot_2026-12-07-15-08-42-026.png", "News", ["Prime minister meets foreign delegation", "Trade and economy discussed", "According to officials", "Protest held downtown", "Reuters"]),
    # Shopping
    ("Screenshot_2026-12-08-16-00-00-027_com.daraz.android.png", "Shopping", ["Wireless earbuds", "Price: 1,250 taka", "Discount 30% off", "Free delivery", "Add to cart"]),
    ("Screenshot_2026-12-08-16-02-19-028.png", "Shopping", ["Your order has been shipped", "Delivery by 12 December", "Cash on delivery", "Track your order", "Thank you for shopping"]),
    ("Screenshot_2026-12-08-16-05-03-029.png", "Shopping", ["Winter sale", "Up to 50% offer on jackets", "Coupon code WINTER50", "Shop now", "In stock"]),
    ("Screenshot_2026-12-08-16-07-48-030.png", "Shopping", ["Smartphone 8GB RAM 128GB", "Price Tk 24,999", "Product review: 4.5 stars", "Buy now", "Store warranty 1 year"]),
    # Finance
    ("Screenshot_2026-12-09-17-00-00-031.png", "Finance", ["bKash", "Send Money successful", "Transaction ID 9HK2L0", "Amount 1,500.00", "New balance"]),
    ("Screenshot_2026-12-09-17-02-25-032.png", "Finance", ["Bank statement", "Account summary", "Deposit and withdrawal", "Available balance", "Interest rate 4%"]),
    ("Screenshot_2026-12-09-17-04-59-033.png", "Finance", ["Payment receipt", "Invoice #INV-2031", "Paid by card", "Total amount 3,200", "VAT included"]),
    ("Screenshot_2026-12-09-17-07-13-034.png", "Finance", ["Nagad", "Cash Out complete", "Transaction successful", "Charge 12.50", "Thank you"]),
    # Social_Chat
    ("Screenshot_2026-12-10-18-00-00-035_com.whatsapp.png", "Social_Chat", ["Rahim", "online", "Are you coming tomorrow?", "yes bro, see you at 5", "ok thanks"]),
    ("Screenshot_2026-12-10-18-02-31-036.png", "Social_Chat", ["Family group", "Forwarded", "Good night everyone", "haha lol", "Reply"]),
    ("Screenshot_2026-12-10-18-05-07-037_com.facebook.orca.png", "Social_Chat", ["Active now", "Missed voice call", "typing...", "seen 10:45 PM", "Send a message"]),
    ("Screenshot_2026-12-10-18-08-40-038.png", "Social_Chat", ["Karim: kothay acho?", "ami bashay", "ok, call me later", "video call ended", "sticker"]),
    # Unclear: little or no useful text
    ("Screenshot_2026-12-11-19-00-00-039.png", "Unclear", ["nice view", "today"]),
    ("Screenshot_2026-12-11-19-02-22-040.png", "Unclear", []),
    ("Screenshot_2026-12-11-19-04-45-041.png", "Unclear", ["hmm", "ok"]),
    ("Screenshot_2026-12-11-19-07-10-042.png", "Unclear", ["sunset at the river"]),
]
